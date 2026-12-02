// Prova del terminale attraverso HTTP vero: richiesta firmata, carta, PIN, notifica a un finto backend.
// Si esegue con:  node --test   (dalla cartella pos-terminal)

import { test, after } from 'node:test'
import assert from 'node:assert/strict'
import { createServer } from 'node:http'
import { canonicalCharge, canonicalResult, sign, validateResult, verify } from './contract.mjs'

const SECRET = 'segreto-http-di-prova'
const received = []
const backend = createServer(async (req, res) => {
  let raw = ''
  for await (const chunk of req) raw += chunk
  received.push({ url: req.url, signature: req.headers['x-signature'], body: JSON.parse(raw) })
  res.writeHead(200, { 'Content-Type': 'application/json' })
  res.end('{}')
})
await new Promise((resolve) => backend.listen(0, '127.0.0.1', resolve))

process.env.NODE_ENV = 'test'
process.env.POS_SECRET = SECRET
process.env.NOTIFY_URL = `http://127.0.0.1:${backend.address().port}/api/v1/payments/notify`
const { server, terminal } = await import('./server.mjs')
await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve))
const base = `http://127.0.0.1:${server.address().port}`

after(async () => {
  server.close()
  backend.close()
})

const call = async (method, path, body, headers = {}) => {
  const response = await fetch(base + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...headers },
    body: body === undefined ? undefined : JSON.stringify(body),
  })
  return { status: response.status, body: await response.json() }
}

const newCharge = (reference, amount = 129.9) => {
  const issuedAt = Math.floor(Date.now() / 1000)
  const body = { reference, terminal: 'MI01-POS', amount, currency: 'EUR', issuedAt, expiresAt: issuedAt + 90 }
  return { body, signature: sign(SECRET, canonicalCharge(body)) }
}

test('salute e stato iniziale', async () => {
  assert.deepEqual((await call('GET', '/health')).body, { status: 'UP' })
  assert.equal((await call('GET', '/state')).body.state, 'IDLE')
  assert.equal((await call('GET', '/nonesiste')).status, 404)
})

test('percorso completo via HTTP: richiesta, carta, PIN, notifica firmata al backend', async () => {
  const c = newCharge('http-1')
  assert.equal((await call('POST', '/charge', c.body, { 'X-Signature': c.signature })).status, 202)
  assert.equal((await call('POST', '/charge', newCharge('http-2').body, { 'X-Signature': newCharge('http-2').signature })).status, 409)
  assert.equal((await call('POST', '/card', { mode: 'CHIP', number: '9000000000000001' })).body.state, 'WAITING_PIN')
  assert.equal((await call('POST', '/pin', { pin: '9999' })).status, 422)
  assert.equal((await call('POST', '/pin', { pin: '1234' })).body.state, 'RESULT')
  await terminal.settled()

  assert.equal(received.length, 1)
  const [n] = received
  assert.equal(n.url, '/api/v1/payments/notify')
  assert.equal(n.body.reference, 'http-1')
  assert.equal(n.body.outcome, 'APPROVED')
  assert.deepEqual(validateResult(n.body), [])
  assert.ok(verify(SECRET, canonicalResult(n.body), n.signature))
  assert.ok(!JSON.stringify(n).includes('9000000000000001'))
})

test('firma sbagliata: 401; corpo non JSON: 400; corpo troppo grande: 413', async () => {
  const c = newCharge('http-3')
  assert.equal((await call('POST', '/charge', c.body, { 'X-Signature': '0'.repeat(64) })).status, 401)
  const bad = await fetch(base + '/charge', { method: 'POST', body: '{non json' })
  assert.equal(bad.status, 400)
  const big = await fetch(base + '/charge', { method: 'POST', body: 'x'.repeat(20_000) })
  assert.equal(big.status, 413)
})

test('annullo dal terminale: notifica CANCELLED', async () => {
  const before = received.length
  const c = newCharge('http-4')
  await call('POST', '/charge', c.body, { 'X-Signature': c.signature })
  assert.equal((await call('POST', '/cancel')).body.state, 'RESULT')
  await terminal.settled()
  assert.equal(received.length, before + 1)
  assert.equal(received.at(-1).body.outcome, 'CANCELLED')
})
