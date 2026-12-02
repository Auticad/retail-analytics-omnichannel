// Contratto tra il backend e il terminale POS (fase 12), lato Node.js.
// Stesse regole di PosContract.java: i due lati si confrontano con gli stessi vettori (contract-vectors.json).
//
// Due messaggi firmati con HMAC-SHA256 e con il segreto del POS (POS_SECRET):
//   Charge  richiesta di pagamento dal backend al terminale, valida 90 secondi
//   Result  esito dal terminale al backend: modalità di lettura, codice di autorizzazione, PIN verificato.
//           Numero di carta, scadenza e PIN non compaiono in nessun campo.

import { createHmac, timingSafeEqual } from 'node:crypto'

export const VERSION = 'POS1'
export const CURRENCY = 'EUR'
export const TIMEOUT_SECONDS = 90
export const CONTACTLESS_PIN_THRESHOLD = 50.0
export const MAX_PIN_ATTEMPTS = 3
export const OUTCOMES = new Set(['APPROVED', 'DECLINED', 'CANCELLED', 'EXPIRED'])
export const READ_MODES = new Set(['CHIP', 'CONTACTLESS', 'STRIPE'])

const TERMINAL_CODE = /^[A-Z0-9]{3,10}-POS$/
const PROVIDER_REFERENCE = /^[A-Za-z0-9._-]{1,60}$/
const AUTH_CODE = /^[0-9]{6}$/
const MAX_DECLINE_REASON = 80

/** Importo con due decimali e punto, come nel testo firmato. */
export const plain = (amount) => Number(amount).toFixed(2)

const nz = (value) => (value === null || value === undefined ? '' : String(value))
const pinText = (pinVerified) => (pinVerified === null || pinVerified === undefined ? '' : pinVerified ? '1' : '0')
const blank = (value) => value === null || value === undefined || String(value).trim() === ''

// ---------------------------------------------------------------- firma

export const sign = (secret, canonical) => createHmac('sha256', secret).update(canonical, 'utf8').digest('hex')

/** Confronto a tempo costante: non rivela quanti caratteri della firma sono corretti. */
export function verify(secret, canonical, signature) {
  if (blank(signature)) return false
  const expected = Buffer.from(sign(secret, canonical), 'utf8')
  const actual = Buffer.from(String(signature).trim().toLowerCase(), 'utf8')
  return expected.length === actual.length && timingSafeEqual(expected, actual)
}

// ---------------------------------------------------------------- richiesta di pagamento

export function canonicalCharge(c) {
  return [VERSION, 'CHARGE', c.reference, c.terminal, plain(c.amount), CURRENCY, c.issuedAt, c.expiresAt].join('|')
}

/** Vero se all'istante indicato la richiesta non vale più (il secondo di scadenza è ancora valido). */
export const isExpiredAt = (charge, nowEpochSecond) => nowEpochSecond > charge.expiresAt

/** Errori di forma, uno per voce; vuoto se la richiesta è accettabile. */
export function validateCharge(c) {
  const errors = []
  if (blank(c.reference) || String(c.reference).includes('|')) errors.push('reference: obbligatorio, senza il carattere |')
  if (typeof c.terminal !== 'string' || !TERMINAL_CODE.test(c.terminal)) errors.push('terminal: codice non valido (esempio MI01-POS)')
  if (!(Number(c.amount) > 0)) errors.push('amount: deve essere maggiore di zero')
  else if (Math.abs(Number(c.amount) * 100 - Math.round(Number(c.amount) * 100)) > 1e-6) errors.push('amount: al massimo due decimali')
  if (!Number.isInteger(c.issuedAt) || !Number.isInteger(c.expiresAt)) errors.push('issuedAt, expiresAt: secondi dal 1/1/1970 UTC')
  else if (c.expiresAt !== c.issuedAt + TIMEOUT_SECONDS) errors.push(`expiresAt: deve essere issuedAt + ${TIMEOUT_SECONDS} secondi`)
  return errors
}

// ---------------------------------------------------------------- esito

export function canonicalResult(r) {
  return [
    VERSION, 'RESULT', r.reference, r.terminal, r.outcome, r.providerReference, plain(r.amount),
    nz(r.readMode), nz(r.authCode), pinText(r.pinVerified), nz(r.declineReason), r.completedAt,
  ].join('|')
}

/** Chip e banda chiedono sempre il PIN; il contactless solo sopra la soglia (strettamente). */
export function pinRequired(readMode, amount) {
  if (readMode === 'CONTACTLESS') return Number(amount) > CONTACTLESS_PIN_THRESHOLD
  return true
}

/** Errori di forma e di coerenza; vuoto se l'esito è accettabile. Controlla anche le regole del PIN. */
export function validateResult(r) {
  const errors = []
  if (blank(r.reference) || String(r.reference).includes('|')) errors.push('reference: obbligatorio, senza il carattere |')
  if (typeof r.terminal !== 'string' || !TERMINAL_CODE.test(r.terminal)) errors.push('terminal: codice non valido (esempio MI01-POS)')
  if (!OUTCOMES.has(r.outcome)) {
    errors.push('outcome: uno tra APPROVED, DECLINED, CANCELLED, EXPIRED')
    return errors
  }
  if (typeof r.providerReference !== 'string' || !PROVIDER_REFERENCE.test(r.providerReference)) {
    errors.push('providerReference: da 1 a 60 caratteri tra lettere, cifre, punto, trattino')
  }
  if (!(Number(r.amount) > 0)) errors.push('amount: deve essere maggiore di zero')
  if (!blank(r.readMode) && !READ_MODES.has(r.readMode)) errors.push('readMode: uno tra CHIP, CONTACTLESS, STRIPE')
  if (!blank(r.authCode) && !AUTH_CODE.test(r.authCode)) errors.push('authCode: sei cifre')
  if (!blank(r.declineReason) && (String(r.declineReason).includes('|') || String(r.declineReason).length > MAX_DECLINE_REASON)) {
    errors.push(`declineReason: al massimo ${MAX_DECLINE_REASON} caratteri, senza il carattere |`)
  }
  if (!(r.completedAt > 0)) errors.push('completedAt: secondi dal 1/1/1970 UTC')
  switch (r.outcome) {
    case 'APPROVED':
      if (blank(r.authCode)) errors.push('authCode: obbligatorio se approvato')
      if (blank(r.readMode)) errors.push('readMode: obbligatorio se approvato')
      if (!blank(r.declineReason)) errors.push('declineReason: non ammesso se approvato')
      if (!blank(r.readMode) && pinRequired(r.readMode, r.amount) && r.pinVerified !== true) {
        errors.push('pinVerified: il PIN era richiesto e non risulta verificato')
      }
      break
    case 'DECLINED':
      if (blank(r.declineReason)) errors.push('declineReason: obbligatorio se rifiutato')
      if (!blank(r.authCode)) errors.push('authCode: non ammesso se rifiutato')
      break
    default: // CANCELLED, EXPIRED
      if (!blank(r.authCode)) errors.push('authCode: non ammesso se annullato o scaduto')
  }
  return errors
}

// ---------------------------------------------------------------- carte

/** Algoritmo di Luhn: raddoppia una cifra su due partendo da destra, la somma deve essere multipla di 10. */
export function luhn(digits) {
  let sum = 0
  for (let i = 0; i < digits.length; i++) {
    let d = Number(digits[digits.length - 1 - i])
    if (i % 2 === 1) {
      d *= 2
      if (d > 9) d -= 9
    }
    sum += d
  }
  return sum % 10 === 0
}
