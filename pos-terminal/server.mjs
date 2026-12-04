// Terminale POS simulato per retail-analytics (fase 12). Nessuna dipendenza esterna: solo i moduli di Node.js.
//
//   POST /charge   richiesta di pagamento dal backend (JSON firmato HMAC in X-Signature)
//                  202 accettata, 401 firma errata, 400 messaggio non valido, 409 terminale occupato,
//                  410 richiesta già scaduta
//   GET  /state    stato per lo schermo del terminale (mai dati della carta)
//   POST /card     lettura della carta: {"mode":"CHIP|CONTACTLESS|STRIPE","number":"9000000000000001"}
//   POST /pin      digitazione del PIN: {"pin":"1234"}
//   POST /cancel   annulla l'operazione in corso
//   GET  /health   controllo di funzionamento
//   GET  /         pagina del terminale (public/index.html, terminale.js, terminale.css), stessa origine
//
// La pagina è consegnata da questo server di proposito: carta e PIN sono digitati qui e vanno solo qui, senza
// attraversare il backend né un altro indirizzo. Le azioni dello schermo (carta, PIN, annulla) respingono con 403
// le richieste che arrivano da un'altra origine, così un sito aperto nello stesso browser non può pilotare il terminale.
//
// Numero della carta e PIN servono solo a decidere l'esito: non sono scritti nei log, non sono conservati
// in memoria e non vengono mai inviati al backend. Il terminale scrive al backend solo all'indirizzo
// configurato (NOTIFY_URL): non esiste un indirizzo di ritorno nel messaggio di richiesta.

import { readFileSync } from 'node:fs'
import { createServer } from 'node:http'
import { createTerminal } from './terminal.mjs'

const PORT = Number(process.env.PORT ?? 8091)
const SECRET = process.env.POS_SECRET ?? 'dev-pos-secret-cambiami'
const NOTIFY_URL = process.env.NOTIFY_URL ?? 'http://host.docker.internal:8081/api/v1/payments/notify'

// Pagina e risorse: un elenco chiuso di percorsi, letto all'avvio. Nessun percorso del file system arriva dalla richiesta.
const PAGINA = {
  '/': ['index.html', 'text/html; charset=utf-8'],
  '/terminale.js': ['terminale.js', 'text/javascript; charset=utf-8'],
  '/terminale.css': ['terminale.css', 'text/css; charset=utf-8'],
}
const RISORSE = Object.fromEntries(
  Object.entries(PAGINA).map(([percorso, [file, tipo]]) => [percorso, { tipo, corpo: readFileSync(new URL(`./public/${file}`, import.meta.url)) }]),
)
const INTESTAZIONI_PAGINA = {
  'Content-Security-Policy':
    "default-src 'none'; script-src 'self'; style-src 'self'; img-src 'self' data:; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'",
  'X-Content-Type-Options': 'nosniff',
  'X-Frame-Options': 'DENY',
  'Referrer-Policy': 'no-referrer',
  'Cache-Control': 'no-store',
}

/** Una richiesta del browser porta Origin: deve essere il terminale stesso. Senza Origin (curl, PowerShell) passa. */
function stessaOrigine(req) {
  const origine = req.headers.origin
  if (origine === undefined) return true
  try {
    return new URL(origine).host === req.headers.host
  } catch {
    return false
  }
}

export const terminal = createTerminal({ secret: SECRET, notifyUrl: NOTIFY_URL })

async function readJson(req) {
  let raw = ''
  for await (const chunk of req) {
    raw += chunk
    if (raw.length > 10_000) throw Object.assign(new Error('corpo troppo grande'), { status: 413 })
  }
  if (raw.trim() === '') return {}
  try {
    return JSON.parse(raw)
  } catch {
    throw Object.assign(new Error('JSON non valido'), { status: 400 })
  }
}

function sendJson(res, status, body) {
  res.writeHead(status, { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' })
  res.end(JSON.stringify(body))
}

function sendResult(res, { status, body }) {
  sendJson(res, status, body)
}

export const server = createServer(async (req, res) => {
  const url = new URL(req.url, `http://localhost:${PORT}`)
  try {
    if (req.method === 'GET' && url.pathname === '/health') return sendJson(res, 200, { status: 'UP' })
    if (req.method === 'GET' && url.pathname === '/state') return sendJson(res, 200, terminal.state())
    if (req.method === 'GET' && RISORSE[url.pathname]) {
      const { tipo, corpo } = RISORSE[url.pathname]
      res.writeHead(200, { 'Content-Type': tipo, ...INTESTAZIONI_PAGINA })
      return res.end(corpo)
    }

    if (req.method === 'POST' && url.pathname === '/charge') {
      return sendResult(res, terminal.charge(await readJson(req), req.headers['x-signature']))
    }
    if (req.method === 'POST' && ['/card', '/pin', '/cancel'].includes(url.pathname) && !stessaOrigine(req)) {
      return sendJson(res, 403, { error: 'FORBIDDEN_ORIGIN', message: 'richiesta da un\'altra origine' })
    }
    if (req.method === 'POST' && url.pathname === '/card') return sendResult(res, terminal.card(await readJson(req)))
    if (req.method === 'POST' && url.pathname === '/pin') return sendResult(res, terminal.pin(await readJson(req)))
    if (req.method === 'POST' && url.pathname === '/cancel') return sendResult(res, terminal.cancel())

    sendJson(res, 404, { error: 'NOT_FOUND' })
  } catch (e) {
    console.log(`errore: ${e.message}`)
    sendJson(res, e.status ?? 500, { error: e.status === 400 || e.status === 413 ? 'BAD_REQUEST' : 'INTERNAL', message: e.status ? e.message : undefined })
  }
})

if (process.env.NODE_ENV !== 'test') {
  setInterval(() => terminal.tick(), 1000).unref()
  server.listen(PORT, () => console.log(`Terminale POS su http://localhost:${PORT} (notifiche a ${NOTIFY_URL})`))
}
