// Prove del terminale POS e del contratto. Si eseguono con:  node --test   (dalla cartella pos-terminal)
// Nessuna rete: orologio, notifiche e consegna sono iniettati.

import { test } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { createTerminal } from './terminal.mjs'
import {
  canonicalCharge, canonicalResult, pinRequired, sign, validateCharge, validateResult, verify,
} from './contract.mjs'

const vectors = JSON.parse(readFileSync(new URL('./contract-vectors.json', import.meta.url), 'utf8'))
const SECRET = vectors.secret
const T0 = vectors.t0
const REF = '3f2b8c1e-5a7d-4e90-9b1a-6c2d4e8f0a11'

// ---------------------------------------------------------------- vettori condivisi con Java

test('i vettori: testo firmato e firma coincidono con quelli di Java', () => {
  const r = vectors.richiesta
  assert.equal(canonicalCharge(r), r.canonical)
  assert.equal(sign(SECRET, r.canonical), r.signature)
  for (const e of vectors.esiti) {
    assert.equal(canonicalResult(e), e.canonical, e.nome)
    assert.equal(sign(SECRET, e.canonical), e.signature, e.nome)
    assert.deepEqual(validateResult(e), [], e.nome)
  }
})

test('la firma di una richiesta non vale come esito e viceversa', () => {
  assert.equal(verify(SECRET, vectors.esiti[0].canonical, vectors.richiesta.signature), false)
  assert.equal(verify(SECRET, vectors.richiesta.canonical, vectors.esiti[0].signature), false)
  assert.equal(verify('altro-segreto', vectors.richiesta.canonical, vectors.richiesta.signature), false)
})

test('soglia del PIN: contactless solo sopra 50,00', () => {
  assert.equal(pinRequired('CONTACTLESS', 50), false)
  assert.equal(pinRequired('CONTACTLESS', 50.01), true)
  assert.equal(pinRequired('CHIP', 1), true)
  assert.equal(pinRequired('STRIPE', 1), true)
})

// ---------------------------------------------------------------- banco di prova

function bench({ amount = 129.9, clock = { t: T0 } } = {}) {
  const sent = []
  const t = createTerminal({
    secret: SECRET,
    notifyUrl: 'http://backend.test/api/v1/payments/notify',
    now: () => clock.t,
    fetchImpl: async (url, init) => {
      sent.push({ url, headers: init.headers, body: JSON.parse(init.body) })
      return { ok: true, status: 200 }
    },
    log: () => {},
    deliveryDelayMs: 0,
  })
  const request = (over = {}) => {
    const body = { reference: REF, terminal: 'MI01-POS', amount, currency: 'EUR', issuedAt: T0, expiresAt: T0 + 90, ...over }
    return { body, signature: sign(SECRET, canonicalCharge(body)) }
  }
  const start = (over) => {
    const r = request(over)
    return t.charge(r.body, r.signature)
  }
  return { t, sent, clock, request, start }
}

// L'esito che parte verso il backend deve avere firma valida sul testo canonico dei suoi campi
function assertSigned(entry) {
  const b = entry.body
  const text = canonicalResult({ ...b, pinVerified: b.pinVerified })
  assert.ok(verify(SECRET, text, entry.headers['X-Signature']), 'firma dell\'esito non valida')
  assert.deepEqual(validateResult(b), [])
}

// ---------------------------------------------------------------- richiesta

test('richiesta valida: 202 e terminale in attesa della carta', () => {
  const { start, t } = bench()
  const r = start()
  assert.equal(r.status, 202)
  assert.equal(r.body.state, 'WAITING_CARD')
  assert.equal(r.body.amount, '129.90')
  assert.equal(t.state().secondsLeft, 90)
})

test('firma errata: 401; messaggio incoerente: 400; già scaduta: 410', () => {
  const { t, request, clock } = bench()
  const ok = request()
  assert.equal(t.charge(ok.body, '0'.repeat(64)).status, 401)
  assert.equal(t.charge(ok.body, undefined).status, 401)
  // importo cambiato dopo la firma: la firma non torna
  assert.equal(t.charge({ ...ok.body, amount: 1 }, ok.signature).status, 401)
  const wrongExpiry = request({ expiresAt: T0 + 91 })
  assert.equal(t.charge(wrongExpiry.body, wrongExpiry.signature).status, 400)
  assert.equal(t.charge({ foo: 1 }, 'x').status, 400)
  clock.t = T0 + 91
  assert.equal(t.charge(ok.body, ok.signature).status, 410)
})

test('terminale occupato: 409 e la prima richiesta non è toccata; la stessa richiesta ripetuta resta 202', () => {
  const { t, request, start } = bench()
  assert.equal(start().status, 202)
  const second = request({ reference: 'altro-carrello' })
  assert.equal(t.charge(second.body, second.signature).status, 409)
  assert.equal(start().status, 202)
  assert.equal(t.state().reference, REF)
})

// ---------------------------------------------------------------- esiti

test('chip, PIN corretto: approvato con codice di sei cifre e PIN verificato', async () => {
  const { t, start, sent } = bench()
  start()
  const c = t.card({ mode: 'CHIP', number: '9000 0000 0000 0001' })
  assert.equal(c.status, 200)
  assert.equal(c.body.state, 'WAITING_PIN')
  assert.equal(c.body.pinAttemptsLeft, 3)
  const p = t.pin({ pin: '1234' })
  assert.equal(p.body.state, 'RESULT')
  await t.settled()
  assert.equal(sent.length, 1)
  const r = sent[0].body
  assert.equal(r.outcome, 'APPROVED')
  assert.match(r.authCode, /^\d{6}$/)
  assert.equal(r.readMode, 'CHIP')
  assert.equal(r.pinVerified, true)
  assert.equal(r.amount, 129.9)
  assertSigned(sent[0])
})

test('nessun dato della carta o del PIN nell\'esito, nello stato o nelle risposte', async () => {
  const { t, start, sent } = bench()
  start()
  const responses = [t.card({ mode: 'CHIP', number: '9000000000000001' }), t.pin({ pin: '1234' })]
  await t.settled()
  const everything = JSON.stringify([sent, responses, t.state()])
  assert.ok(!everything.includes('9000000000000001'))
  assert.ok(!everything.includes('"1234"')) // il PIN come valore di un campo
  assert.deepEqual(Object.keys(sent[0].body).sort(), [
    'amount', 'authCode', 'completedAt', 'declineReason', 'outcome', 'pinVerified', 'providerReference',
    'readMode', 'reference', 'terminal',
  ])
})

test('contactless fino a 50,00: nessun PIN, approvato con PIN non verificato', async () => {
  const { t, start, sent } = bench({ amount: 34.9 })
  start()
  const c = t.card({ mode: 'CONTACTLESS', number: '9000000000000001' })
  assert.equal(c.body.state, 'RESULT')
  await t.settled()
  assert.equal(sent[0].body.outcome, 'APPROVED')
  assert.equal(sent[0].body.pinVerified, false)
  assertSigned(sent[0])
})

test('contactless sopra 50,00: chiede il PIN', () => {
  const { t, start } = bench({ amount: 50.01 })
  start()
  assert.equal(t.card({ mode: 'CONTACTLESS', number: '9000000000000001' }).body.state, 'WAITING_PIN')
})

for (const [number, reason] of [
  ['9000000000000019', 'Fondi insufficienti'],
  ['9000000000000027', 'Carta bloccata'],
  ['9000000000000035', 'Pagamento rifiutato dalla banca'],
]) {
  test(`carta ${number}: rifiutata, «${reason}»`, async () => {
    const { t, start, sent } = bench()
    start()
    t.card({ mode: 'STRIPE', number })
    t.pin({ pin: '1234' })
    await t.settled()
    assert.equal(sent[0].body.outcome, 'DECLINED')
    assert.equal(sent[0].body.declineReason, reason)
    assert.equal(sent[0].body.authCode, null)
    assertSigned(sent[0])
  })
}

test('PIN errato tre volte: rifiutato «PIN errato» al terzo tentativo', async () => {
  const { t, start, sent } = bench()
  start()
  t.card({ mode: 'CHIP', number: '9000000000000001' })
  const first = t.pin({ pin: '0000' })
  assert.equal(first.status, 422)
  assert.equal(first.body.attemptsLeft, 2)
  assert.equal(t.pin({ pin: '1111' }).body.attemptsLeft, 1)
  assert.equal(t.pin({ pin: '2222' }).body.state, 'RESULT')
  await t.settled()
  assert.equal(sent[0].body.outcome, 'DECLINED')
  assert.equal(sent[0].body.declineReason, 'PIN errato')
  assert.equal(sent[0].body.pinVerified, false)
  assertSigned(sent[0])
})

test('chip non leggibile: errore, poi banda approvata; tre letture fallite: rifiutato', async () => {
  const a = bench()
  a.start()
  const bad = a.t.card({ mode: 'CHIP', number: '9000000000000043' })
  assert.equal(bad.status, 422)
  assert.equal(bad.body.readsLeft, 2)
  assert.equal(a.t.card({ mode: 'STRIPE', number: '9000000000000043' }).body.state, 'WAITING_PIN')

  const b = bench()
  b.start()
  b.t.card({ mode: 'CHIP', number: '9000000000000043' })
  b.t.card({ mode: 'CHIP', number: '9000000000000043' })
  assert.equal(b.t.card({ mode: 'CHIP', number: '9000000000000043' }).body.state, 'RESULT')
  await b.t.settled()
  assert.equal(b.sent[0].body.declineReason, 'Lettura non riuscita')
  assertSigned(b.sent[0])
})

test('numero non valido o modalità sconosciuta: nessun effetto sull\'operazione', () => {
  const { t, start } = bench()
  start()
  assert.equal(t.card({ mode: 'CHIP', number: '1234 5678 9012 3456' }).status, 422)
  assert.equal(t.card({ mode: 'NFC', number: '9000000000000001' }).status, 400)
  assert.equal(t.state().state, 'WAITING_CARD')
})

test('annullato dal terminale: CANCELLED, nessun codice di autorizzazione', async () => {
  const { t, start, sent } = bench()
  start()
  assert.equal(t.cancel().body.state, 'RESULT')
  await t.settled()
  assert.equal(sent[0].body.outcome, 'CANCELLED')
  assert.equal(sent[0].body.authCode, null)
  assertSigned(sent[0])
  assert.equal(t.cancel().status, 409)
})

test('nessuna azione per 90 secondi: EXPIRED, e il secondo di scadenza è ancora valido', async () => {
  const { t, start, sent, clock } = bench()
  start()
  clock.t = T0 + 90
  t.tick()
  assert.equal(t.state().state, 'WAITING_CARD')
  clock.t = T0 + 91
  t.tick()
  await t.settled()
  assert.equal(sent[0].body.outcome, 'EXPIRED')
  assert.equal(sent[0].body.completedAt, T0 + 90)
  assertSigned(sent[0])
})

test('dopo l\'esito il terminale accetta una nuova richiesta, ma non rieseguire la stessa', async () => {
  const { t, start, request } = bench()
  start()
  t.cancel()
  await t.settled()
  assert.equal(start().status, 409) // stesso riferimento: già gestito
  const next = request({ reference: 'secondo-carrello' })
  assert.equal(t.charge(next.body, next.signature).status, 202)
})

test('notifica non consegnata: nuovi tentativi, poi esito dichiarato non consegnato', async () => {
  const sent = []
  const t = createTerminal({
    secret: SECRET, notifyUrl: 'http://backend.test/', now: () => T0, log: () => {}, deliveryAttempts: 3, deliveryDelayMs: 0,
    fetchImpl: async () => { sent.push(1); throw new Error('connessione rifiutata') },
  })
  const body = { reference: REF, terminal: 'MI01-POS', amount: 20, issuedAt: T0, expiresAt: T0 + 90 }
  t.charge(body, sign(SECRET, canonicalCharge(body)))
  t.cancel()
  await t.settled()
  assert.equal(sent.length, 3)
  assert.match(t.state().last.notice, /non consegnata/)
})

test('un 4xx del backend non si ripete (è una risposta, non un guasto)', async () => {
  let calls = 0
  const t = createTerminal({
    secret: SECRET, notifyUrl: 'http://backend.test/', now: () => T0, log: () => {}, deliveryAttempts: 5, deliveryDelayMs: 0,
    fetchImpl: async () => { calls++; return { ok: false, status: 409 } },
  })
  const body = { reference: REF, terminal: 'MI01-POS', amount: 20, issuedAt: T0, expiresAt: T0 + 90 }
  t.charge(body, sign(SECRET, canonicalCharge(body)))
  t.cancel()
  await t.settled()
  assert.equal(calls, 1)
  assert.match(t.state().last.notice, /rifiutata \(HTTP 409\)/)
})

test('validateCharge e validateResult segnalano gli errori di forma', () => {
  assert.ok(validateCharge({ reference: 'a|b', terminal: 'x', amount: 0, issuedAt: 1, expiresAt: 2 }).length >= 3)
  assert.ok(validateResult({ reference: REF, terminal: 'MI01-POS', outcome: 'APPROVED', providerReference: 'P1', amount: 10,
    readMode: 'CHIP', authCode: '123456', pinVerified: false, completedAt: 5 }).some((e) => e.startsWith('pinVerified')))
})
