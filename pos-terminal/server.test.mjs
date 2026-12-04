// Prova del terminale attraverso HTTP vero: richiesta firmata, carta, PIN, notifica a un finto backend.
// Si esegue con:  node --test   (dalla cartella pos-terminal)

import { test, after, mock } from 'node:test'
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

test('la pagina del terminale: HTML, script e stile della stessa origine, con politica di sicurezza stretta', async () => {
  const pagina = await fetch(base + '/')
  assert.equal(pagina.status, 200)
  assert.match(pagina.headers.get('content-type'), /^text\/html/)
  const csp = pagina.headers.get('content-security-policy')
  assert.match(csp, /default-src 'none'/)
  assert.match(csp, /connect-src 'self'/)
  assert.match(csp, /frame-ancestors 'none'/)
  assert.doesNotMatch(csp, /unsafe-inline|unsafe-eval/)
  assert.equal(pagina.headers.get('cache-control'), 'no-store')
  const html = await pagina.text()
  // nessuna risorsa esterna e nessuno script o stile dentro la pagina
  assert.doesNotMatch(html, /https?:\/\//)
  assert.doesNotMatch(html, /<script(?![^>]*\bsrc=)/)
  assert.doesNotMatch(html, /\sstyle=/)
  assert.match(html, /src="\/terminale\.js"/)
  assert.match(html, /href="\/terminale\.css"/)

  const js = await fetch(base + '/terminale.js')
  assert.equal(js.status, 200)
  assert.match(js.headers.get('content-type'), /^text\/javascript/)
  const css = await fetch(base + '/terminale.css')
  assert.equal(css.status, 200)
  assert.match(css.headers.get('content-type'), /^text\/css/)
})

test('lo script della pagina parla solo con il terminale: nessun indirizzo assoluto e nessun invio verso il backend', async () => {
  const script = await (await fetch(base + '/terminale.js')).text()
  assert.doesNotMatch(script, /https?:\/\//)
  assert.doesNotMatch(script, /localStorage|sessionStorage|document\.cookie|indexedDB/)
  // le uniche chiamate di rete sono verso questi percorsi relativi
  const percorsi = [...script.matchAll(/chiama\('(GET|POST)', '([^']+)'/g)].map((m) => m[2])
  assert.deepEqual([...new Set(percorsi)].sort(), ['/cancel', '/card', '/pin', '/state'])
})

test('percorsi fuori dall\'elenco: 404, anche con tentativi di uscire dalla cartella', async () => {
  for (const percorso of ['/server.mjs', '/public/index.html', '/index.html', '/..%2fserver.mjs', '/%2e%2e/server.mjs']) {
    assert.equal((await fetch(base + percorso)).status, 404, percorso)
  }
})

test('azioni dello schermo da un\'altra origine: 403 e nessun effetto sul terminale', async () => {
  const c = newCharge('http-origine')
  await call('POST', '/charge', c.body, { 'X-Signature': c.signature })
  for (const [percorso, corpo] of [['/card', { mode: 'CHIP', number: '9000000000000001' }], ['/pin', { pin: '1234' }], ['/cancel', undefined]]) {
    for (const origine of ['http://sito-esterno.example', 'null']) {
      const r = await call('POST', percorso, corpo, { Origin: origine })
      assert.equal(r.status, 403, `${percorso} da ${origine}`)
      assert.equal(r.body.error, 'FORBIDDEN_ORIGIN')
    }
  }
  assert.equal((await call('GET', '/state')).body.state, 'WAITING_CARD')
  // la stessa origine del terminale è ammessa, e così chi non manda Origin (curl, PowerShell)
  assert.equal((await call('POST', '/card', { mode: 'CHIP', number: '9000000000000001' }, { Origin: base })).status, 200)
  assert.equal((await call('POST', '/cancel')).body.state, 'RESULT')
  await terminal.settled()
})

test('numero della carta e PIN non compaiono nei log del terminale né nella notifica', async () => {
  const righe = mock.method(console, 'log', () => undefined)
  try {
    const prima = received.length
    const c = newCharge('http-log')
    await call('POST', '/charge', c.body, { 'X-Signature': c.signature })
    await call('POST', '/card', { mode: 'CHIP', number: '9000000000000001' })
    await call('POST', '/pin', { pin: '4321' })
    await call('POST', '/pin', { pin: '1234' })
    await terminal.settled()
    const testo = righe.mock.calls.map((chiamata) => chiamata.arguments.join(' ')).join('\n')
    assert.ok(testo.includes('http-log'), 'il log del terminale ha scritto qualcosa')
    assert.ok(!testo.includes('1234') && !testo.includes('4321'), 'PIN nei log')
    assert.ok(!testo.includes('9000000000000001') && !testo.includes('0000000001'), 'carta nei log')
    const notifica = JSON.stringify(received.slice(prima))
    assert.ok(!notifica.includes('1234') && !notifica.includes('4321') && !notifica.includes('900000000000'), 'dati sensibili nella notifica')
  } finally {
    righe.mock.restore()
  }
})
