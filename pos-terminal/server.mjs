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
//
// Numero della carta e PIN servono solo a decidere l'esito: non sono scritti nei log, non sono conservati
// in memoria e non vengono mai inviati al backend. Il terminale scrive al backend solo all'indirizzo
// configurato (NOTIFY_URL): non esiste un indirizzo di ritorno nel messaggio di richiesta.

import { createServer } from 'node:http'
import { createTerminal } from './terminal.mjs'

const PORT = Number(process.env.PORT ?? 8091)
const SECRET = process.env.POS_SECRET ?? 'dev-pos-secret-cambiami'
const NOTIFY_URL = process.env.NOTIFY_URL ?? 'http://host.docker.internal:8081/api/v1/payments/notify'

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

    if (req.method === 'POST' && url.pathname === '/charge') {
      return sendResult(res, terminal.charge(await readJson(req), req.headers['x-signature']))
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
