// Terminale POS simulato: macchina a stati, senza rete né orologio propri (si iniettano: i test li governano).
//
//   IDLE -> WAITING_CARD -> WAITING_PIN -> RESULT        (chip e banda; contactless sopra 50,00 EUR)
//   IDLE -> WAITING_CARD -> RESULT                        (contactless fino a 50,00 EUR, nessun PIN)
//
// Il numero della carta e il PIN servono solo a decidere l'esito: non vengono scritti nei log, non restano
// in memoria dopo l'operazione e non escono dal terminale. Dell'esito partono solo i campi del contratto.

import { randomBytes, randomInt } from 'node:crypto'
import {
  MAX_PIN_ATTEMPTS, READ_MODES, TIMEOUT_SECONDS, canonicalCharge, canonicalResult, isExpiredAt, luhn, pinRequired,
  plain, sign, validateCharge, validateResult, verify,
} from './contract.mjs'

/** Carte di prova (numeri fittizi che superano il controllo di Luhn). Ogni altro numero valido è approvato. */
export const TEST_CARDS = {
  '9000000000000001': { outcome: 'APPROVED' },
  '9000000000000019': { outcome: 'DECLINED', reason: 'Fondi insufficienti' },
  '9000000000000027': { outcome: 'DECLINED', reason: 'Carta bloccata' },
  '9000000000000035': { outcome: 'DECLINED', reason: 'Pagamento rifiutato dalla banca' },
}
/** Con lettura chip questa carta dà sempre errore di lettura; con banda o contactless è approvata. */
export const CHIP_UNREADABLE_CARD = '9000000000000043'
export const TEST_PIN = '1234'
export const MAX_READ_FAILURES = 3

const LAST_KEPT = 200

export function createTerminal({
  secret,
  notifyUrl,
  now = () => Math.floor(Date.now() / 1000),
  fetchImpl = (...args) => fetch(...args),
  log = (line) => console.log(line),
  deliveryAttempts = 5,
  deliveryDelayMs = 2000,
} = {}) {
  let state = 'IDLE'
  let current = null // { charge, readMode, rule, readFailures, pinAttempts }
  let last = null // sintesi dell'ultimo esito, per lo schermo
  const done = [] // riferimenti già chiusi: una richiesta non si riesegue
  let deliveries = Promise.resolve()

  const isActive = () => state === 'WAITING_CARD' || state === 'WAITING_PIN'

  // ---------------------------------------------------------------- richiesta dal backend

  /** body: JSON della richiesta; signature: intestazione X-Signature. Risponde {status, body}. */
  function charge(body, signature) {
    const c = readCharge(body)
    if (!c) return { status: 400, body: { error: 'BAD_REQUEST', errors: ['corpo non valido: reference, terminal, amount, issuedAt, expiresAt'] } }
    if (!verify(secret, canonicalCharge(c), signature)) return { status: 401, body: { error: 'BAD_SIGNATURE' } }
    const errors = validateCharge(c)
    if (errors.length) return { status: 400, body: { error: 'BAD_REQUEST', errors } }
    if (isExpiredAt(c, now())) return { status: 410, body: { error: 'EXPIRED', message: 'la richiesta è già scaduta' } }
    if (isActive()) {
      // stessa richiesta ripetuta (ritrasmissione del backend): nessun effetto, stessa risposta
      if (current.charge.reference === c.reference) return { status: 202, body: snapshot() }
      return { status: 409, body: { error: 'BUSY', message: 'il terminale ha un pagamento in corso' } }
    }
    if (done.includes(c.reference)) return { status: 409, body: { error: 'ALREADY_HANDLED', message: 'richiesta già eseguita' } }
    current = { charge: c, readMode: null, rule: null, readFailures: 0, pinAttempts: 0 }
    state = 'WAITING_CARD'
    last = null
    log(`richiesta ${c.reference} accettata: ${plain(c.amount)} EUR su ${c.terminal}`)
    return { status: 202, body: snapshot() }
  }

  function readCharge(b) {
    if (!b || typeof b !== 'object') return null
    const { reference, terminal, amount, issuedAt, expiresAt } = b
    if (typeof reference !== 'string' || typeof terminal !== 'string') return null
    if (!(typeof amount === 'number' || typeof amount === 'string') || Number.isNaN(Number(amount))) return null
    if (b.currency !== undefined && b.currency !== 'EUR') return null
    return { reference, terminal, amount: Number(amount), issuedAt, expiresAt }
  }

  // ---------------------------------------------------------------- azioni sul terminale

  /** Lettura della carta. Il numero non viene conservato: si tiene solo la regola che ne deriva. */
  function card({ mode, number } = {}) {
    if (state !== 'WAITING_CARD') return { status: 409, body: { error: 'NO_CARD_EXPECTED', state } }
    if (!READ_MODES.has(mode)) return { status: 400, body: { error: 'BAD_READ_MODE', message: 'modalità: CHIP, CONTACTLESS o STRIPE' } }
    const digits = String(number ?? '').replace(/[\s-]/g, '')
    if (!/^\d{13,19}$/.test(digits) || !luhn(digits)) {
      return { status: 422, body: { error: 'INVALID_CARD', message: 'numero di carta non valido' } }
    }
    if (digits === CHIP_UNREADABLE_CARD && mode === 'CHIP') {
      current.readFailures += 1
      if (current.readFailures >= MAX_READ_FAILURES) {
        current.readMode = 'CHIP'
        publish({ outcome: 'DECLINED', declineReason: 'Lettura non riuscita', pinVerified: null })
        return { status: 200, body: snapshot() }
      }
      return { status: 422, body: { error: 'READ_FAILED', message: 'lettura del chip non riuscita: riprova o usa banda o contactless', readsLeft: MAX_READ_FAILURES - current.readFailures } }
    }
    current.readMode = mode
    current.rule = TEST_CARDS[digits] ?? { outcome: 'APPROVED' }
    if (pinRequired(mode, current.charge.amount)) {
      state = 'WAITING_PIN'
      current.pinAttempts = 0
      return { status: 200, body: snapshot() }
    }
    settle(false)
    return { status: 200, body: snapshot() }
  }

  /** Digitazione del PIN: tre tentativi, poi rifiuto. Il PIN non viene conservato. */
  function pin({ pin: typed } = {}) {
    if (state !== 'WAITING_PIN') return { status: 409, body: { error: 'NO_PIN_EXPECTED', state } }
    if (!/^\d{4}$/.test(String(typed ?? ''))) return { status: 400, body: { error: 'BAD_PIN_FORMAT', message: 'il PIN è di 4 cifre' } }
    if (String(typed) === TEST_PIN) {
      settle(true)
      return { status: 200, body: snapshot() }
    }
    current.pinAttempts += 1
    if (current.pinAttempts >= MAX_PIN_ATTEMPTS) {
      publish({ outcome: 'DECLINED', declineReason: 'PIN errato', pinVerified: false })
      return { status: 200, body: snapshot() }
    }
    return { status: 422, body: { error: 'WRONG_PIN', attemptsLeft: MAX_PIN_ATTEMPTS - current.pinAttempts } }
  }

  /** Annulla l'operazione in corso (pulsante sul terminale). */
  function cancel() {
    if (!isActive()) return { status: 409, body: { error: 'NOTHING_TO_CANCEL', state } }
    publish({ outcome: 'CANCELLED', pinVerified: state === 'WAITING_PIN' ? false : null })
    return { status: 200, body: snapshot() }
  }

  /** Da richiamare ogni secondo: chiude con EXPIRED la richiesta rimasta senza azioni oltre la scadenza. */
  function tick() {
    if (isActive() && isExpiredAt(current.charge, now())) {
      publish({ outcome: 'EXPIRED', pinVerified: state === 'WAITING_PIN' ? false : null, completedAt: current.charge.expiresAt })
    }
  }

  // ---------------------------------------------------------------- esito

  function settle(pinVerified) {
    if (current.rule.outcome === 'APPROVED') {
      publish({ outcome: 'APPROVED', pinVerified, authCode: String(randomInt(0, 1_000_000)).padStart(6, '0') })
    } else {
      publish({ outcome: 'DECLINED', pinVerified, declineReason: current.rule.reason })
    }
  }

  function publish({ outcome, pinVerified = null, authCode = null, declineReason = null, completedAt = now() }) {
    const { charge: c, readMode } = current
    const result = {
      reference: c.reference,
      terminal: c.terminal,
      outcome,
      providerReference: `POS-${c.terminal.replace(/-POS$/, '')}-${Date.now().toString(36).toUpperCase()}${randomBytes(2).toString('hex').toUpperCase()}`,
      amount: plain(c.amount),
      readMode: readMode ?? null,
      authCode,
      pinVerified,
      declineReason,
      completedAt,
    }
    const errors = validateResult(result)
    if (errors.length) throw new Error(`esito incoerente: ${errors.join('; ')}`) // errore di programmazione, non dell'utente
    done.push(c.reference)
    if (done.length > LAST_KEPT) done.shift()
    state = 'RESULT'
    last = { reference: c.reference, outcome, providerReference: result.providerReference, declineReason, readMode: result.readMode, pinVerified, notice: 'invio in corso' }
    current = null
    log(`esito ${result.reference}: ${outcome}${declineReason ? ` (${declineReason})` : ''}`)
    const entry = last
    deliveries = deliveries.then(() => deliver(result).then((notice) => { entry.notice = notice }))
  }

  /** Notifica firmata al backend, con qualche nuovo tentativo se il backend non risponde. */
  async function deliver(result) {
    const payload = {
      reference: result.reference,
      terminal: result.terminal,
      outcome: result.outcome,
      providerReference: result.providerReference,
      amount: Number(result.amount),
      readMode: result.readMode,
      authCode: result.authCode,
      pinVerified: result.pinVerified,
      declineReason: result.declineReason,
      completedAt: result.completedAt,
    }
    const signature = sign(secret, canonicalResult(result))
    for (let attempt = 1; attempt <= deliveryAttempts; attempt++) {
      try {
        const response = await fetchImpl(notifyUrl, {
          method: 'POST',
          headers: { 'Content-Type': 'application/json', 'X-Signature': signature },
          body: JSON.stringify(payload),
        })
        log(`notifica ${result.reference} tentativo ${attempt}: HTTP ${response.status}`)
        if (response.ok) return `ricevuta (HTTP ${response.status})`
        if (response.status < 500) return `rifiutata (HTTP ${response.status})`
      } catch (e) {
        log(`notifica ${result.reference} tentativo ${attempt}: ${e.message}`)
      }
      if (attempt < deliveryAttempts && deliveryDelayMs > 0) await new Promise((r) => setTimeout(r, deliveryDelayMs))
    }
    return 'non consegnata: il backend è avviato sulla porta 8081?'
  }

  // ---------------------------------------------------------------- stato per lo schermo

  /** Mai dati della carta: solo ciò che serve a disegnare lo schermo. */
  function snapshot() {
    const c = current?.charge
    return {
      state,
      terminal: c?.terminal ?? null,
      reference: c?.reference ?? last?.reference ?? null,
      amount: c ? plain(c.amount) : null,
      expiresAt: c?.expiresAt ?? null,
      secondsLeft: c ? Math.max(0, c.expiresAt - now()) : null,
      readMode: current?.readMode ?? null,
      pinRequired: c && current.readMode ? pinRequired(current.readMode, c.amount) : null,
      pinAttemptsLeft: state === 'WAITING_PIN' ? MAX_PIN_ATTEMPTS - current.pinAttempts : null,
      timeoutSeconds: TIMEOUT_SECONDS,
      last,
    }
  }

  return {
    charge, card, pin, cancel, tick,
    state: snapshot,
    /** Attende la consegna delle notifiche in corso (per i test e per l'arresto ordinato). */
    settled: () => deliveries,
  }
}
