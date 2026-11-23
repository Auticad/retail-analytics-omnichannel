// Simulatore di pagamento con carta per retail-analytics (fase 4).
// Nessuna dipendenza esterna: solo i moduli di Node.js. Nessun marchio reale, nessun dato salvato.
//
//   GET  /pay?ref&amount&return&sig  pagina di pagamento (link firmato dal backend)
//   POST /pay                         esito: notifica firmata al backend, poi ritorno al negozio
//   POST /resend                      reinvia la stessa notifica (prova dell'idempotenza)
//   GET  /health                      controllo di funzionamento
//
// Il numero della carta serve solo a calcolare l'esito: non viene scritto nei log, non viene
// conservato in memoria e non viene inviato al backend.

import { createServer } from 'node:http'
import { createHmac, randomBytes, timingSafeEqual } from 'node:crypto'

const PORT = Number(process.env.PORT ?? 8090)
const SECRET = process.env.PAYMENT_SECRET ?? 'dev-secret-cambiami'
const NOTIFY_URL = process.env.NOTIFY_URL ?? 'http://host.docker.internal:8081/api/v1/payments/notify'

// Carte di prova (numeri fittizi che superano il controllo di Luhn). Ogni altro numero valido è approvato.
const TEST_CARDS = {
  '9000000000000001': { outcome: 'APPROVED' },
  '9000000000000019': { outcome: 'DECLINED', reason: 'Fondi insufficienti' },
  '9000000000000027': { outcome: 'DECLINED', reason: 'Carta bloccata' },
  '9000000000000035': { outcome: 'DECLINED', reason: 'Pagamento rifiutato dalla banca' },
}

// Esiti già prodotti, per riferimento: un secondo invio dello stesso modulo non addebita due volte
const results = new Map()

const sign = (text) => createHmac('sha256', SECRET).update(text, 'utf8').digest('hex')

function verify(text, signature) {
  const expected = Buffer.from(sign(text), 'utf8')
  const actual = Buffer.from(String(signature ?? '').toLowerCase(), 'utf8')
  return expected.length === actual.length && timingSafeEqual(expected, actual)
}

// Algoritmo di Luhn: raddoppia una cifra su due partendo da destra, la somma deve essere multipla di 10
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

function expired(expiry) {
  const m = /^(\d{2})\/(\d{2})$/.exec(expiry ?? '')
  if (!m) return null
  const month = Number(m[1])
  if (month < 1 || month > 12) return null
  const now = new Date()
  const endOfMonth = new Date(2000 + Number(m[2]), month, 1) // primo giorno del mese successivo
  return endOfMonth <= now
}

const escape = (s) =>
  String(s ?? '').replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c])

function page(title, body) {
  return `<!DOCTYPE html><html lang="it"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1"><title>${escape(title)}</title>
<style>
 body{font-family:system-ui,sans-serif;background:#f4f5f7;color:#1f2933;margin:0;display:flex;justify-content:center}
 main{background:#fff;margin:40px 16px;padding:28px 32px;border-radius:10px;max-width:440px;width:100%;box-shadow:0 2px 10px rgba(0,0,0,.08)}
 h1{font-size:1.25rem;margin:0 0 4px} .muted{color:#616e7c;font-size:.9rem} .amount{font-size:2rem;font-weight:700;margin:16px 0}
 label{display:block;margin:12px 0 4px;font-size:.9rem} input{width:100%;box-sizing:border-box;padding:9px 10px;border:1px solid #cbd2d9;border-radius:6px;font-size:1rem}
 .row{display:flex;gap:12px} .row>div{flex:1} button,.button{display:inline-block;margin-top:18px;padding:10px 18px;border:0;border-radius:6px;background:#2f6fde;color:#fff;font-size:1rem;cursor:pointer;text-decoration:none}
 .error{background:#fdecea;color:#a61b1b;padding:8px 10px;border-radius:6px;margin-top:12px} .ok{color:#1e7b34} .ko{color:#a61b1b}
 table{width:100%;font-size:.85rem;border-collapse:collapse;margin-top:16px} td{padding:3px 0;border-bottom:1px solid #eee}
</style></head><body><main>${body}</main></body></html>`
}

function payForm(q, error) {
  const cards = Object.entries(TEST_CARDS)
    .map(([n, r]) => `<tr><td><code>${n.replace(/(\d{4})(?=\d)/g, '$1 ')}</code></td><td>${r.outcome === 'APPROVED' ? 'approvata' : escape(r.reason)}</td></tr>`)
    .join('')
  return page('Pagamento simulato', `
<h1>Simulatore di pagamento</h1>
<p class="muted">Ambiente di prova: nessun addebito reale. Ordine ${escape(q.ref)}</p>
<div class="amount">€ ${escape(q.amount)}</div>
${error ? `<p class="error">${escape(error)}</p>` : ''}
<form method="post" action="/pay" autocomplete="off">
 <input type="hidden" name="ref" value="${escape(q.ref)}"><input type="hidden" name="amount" value="${escape(q.amount)}">
 <input type="hidden" name="return" value="${escape(q.return)}"><input type="hidden" name="sig" value="${escape(q.sig)}">
 <label>Intestatario<input name="holder" required maxlength="60"></label>
 <label>Numero della carta<input name="card" required inputmode="numeric" maxlength="23" placeholder="9000 0000 0000 0001"></label>
 <div class="row"><div><label>Scadenza (MM/AA)<input name="expiry" required maxlength="5" placeholder="12/28"></label></div>
 <div><label>CVV<input name="cvv" required inputmode="numeric" maxlength="4"></label></div></div>
 <button type="submit">Paga € ${escape(q.amount)}</button>
</form>
<table><tr><td colspan="2"><strong>Carte di prova</strong> (qualsiasi altro numero valido è approvato)</td></tr>${cards}</table>`)
}

function resultPage(ref, result, returnUrl, notice) {
  const back = `${returnUrl}${returnUrl.includes('?') ? '&' : '?'}checkout=${encodeURIComponent(ref)}`
  const approved = result.outcome === 'APPROVED'
  return page('Esito del pagamento', `
<meta http-equiv="refresh" content="8;url=${escape(back)}">
<h1 class="${approved ? 'ok' : 'ko'}">${approved ? 'Pagamento approvato' : 'Pagamento rifiutato'}</h1>
${approved ? '' : `<p>${escape(result.reason)}</p>`}
<p class="muted">Riferimento ${escape(result.providerReference)} · notifica al negozio: ${escape(notice)}</p>
<a class="button" href="${escape(back)}">Torna al negozio</a>
<form method="post" action="/resend"><input type="hidden" name="ref" value="${escape(ref)}">
<input type="hidden" name="return" value="${escape(returnUrl)}">
<button type="submit" style="background:#616e7c">Reinvia notifica (prova idempotenza)</button></form>`)
}

async function notifyBackend(ref, result) {
  const body = {
    reference: ref,
    outcome: result.outcome,
    providerReference: result.providerReference,
    amount: Number(result.amount),
    declineReason: result.reason ?? null,
  }
  const canonical = [ref, result.outcome, result.providerReference, result.amount, result.reason ?? ''].join('|')
  for (let attempt = 1; attempt <= 3; attempt++) {
    try {
      const response = await fetch(NOTIFY_URL, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json', 'X-Signature': sign(canonical) },
        body: JSON.stringify(body),
      })
      console.log(`notifica ${ref} tentativo ${attempt}: HTTP ${response.status}`)
      if (response.ok) return `ricevuta (HTTP ${response.status})`
      if (response.status < 500) return `rifiutata (HTTP ${response.status})`
    } catch (e) {
      console.log(`notifica ${ref} tentativo ${attempt}: ${e.message}`)
    }
    await new Promise((r) => setTimeout(r, 1000))
  }
  return 'non consegnata: il backend è avviato sulla porta 8081?'
}

async function readForm(req) {
  let raw = ''
  for await (const chunk of req) {
    raw += chunk
    if (raw.length > 10_000) throw new Error('modulo troppo grande')
  }
  return Object.fromEntries(new URLSearchParams(raw))
}

function send(res, status, html) {
  res.writeHead(status, { 'Content-Type': 'text/html; charset=utf-8', 'Cache-Control': 'no-store' })
  res.end(html)
}

const signedQuery = (q) => q.ref && /^\d+\.\d{2}$/.test(q.amount ?? '') && q.return && verify(`${q.ref}|${q.amount}|${q.return}`, q.sig)

const server = createServer(async (req, res) => {
  const url = new URL(req.url, `http://localhost:${PORT}`)
  try {
    if (req.method === 'GET' && url.pathname === '/health') {
      res.writeHead(200, { 'Content-Type': 'application/json' })
      return res.end('{"status":"UP"}')
    }

    if (req.method === 'GET' && url.pathname === '/pay') {
      const q = Object.fromEntries(url.searchParams)
      if (!signedQuery(q)) return send(res, 400, page('Link non valido', '<h1>Link di pagamento non valido</h1><p>Firma assente o errata.</p>'))
      if (results.has(q.ref)) return send(res, 200, resultPage(q.ref, results.get(q.ref), q.return, 'già inviata'))
      return send(res, 200, payForm(q))
    }

    if (req.method === 'POST' && url.pathname === '/pay') {
      const form = await readForm(req)
      if (!signedQuery(form)) return send(res, 400, page('Link non valido', '<h1>Richiesta non valida</h1>'))
      if (results.has(form.ref)) return send(res, 200, resultPage(form.ref, results.get(form.ref), form.return, 'già inviata'))

      const digits = String(form.card ?? '').replace(/[\s-]/g, '')
      if (!/^\d{13,19}$/.test(digits) || !luhn(digits)) return send(res, 200, payForm(form, 'Numero di carta non valido'))
      const isExpired = expired(form.expiry)
      if (isExpired === null) return send(res, 200, payForm(form, 'Scadenza non valida: usa il formato MM/AA'))
      if (!/^\d{3,4}$/.test(form.cvv ?? '')) return send(res, 200, payForm(form, 'CVV non valido'))

      const rule = isExpired ? { outcome: 'DECLINED', reason: 'Carta scaduta' } : (TEST_CARDS[digits] ?? { outcome: 'APPROVED' })
      const result = {
        outcome: rule.outcome,
        reason: rule.reason,
        amount: form.amount,
        providerReference: `SIM-${randomBytes(6).toString('hex').toUpperCase()}`,
      }
      results.set(form.ref, result) // il numero della carta non entra qui
      const notice = await notifyBackend(form.ref, result)
      return send(res, 200, resultPage(form.ref, result, form.return, notice))
    }

    if (req.method === 'POST' && url.pathname === '/resend') {
      const form = await readForm(req)
      const result = results.get(form.ref)
      if (!result) return send(res, 404, page('Non trovato', '<h1>Nessun pagamento con questo riferimento</h1>'))
      const notice = await notifyBackend(form.ref, result)
      return send(res, 200, resultPage(form.ref, result, form.return ?? '/', `reinviata: ${notice}`))
    }

    send(res, 404, page('Non trovato', '<h1>Pagina non trovata</h1>'))
  } catch (e) {
    console.log(`errore: ${e.message}`)
    send(res, 500, page('Errore', '<h1>Errore del simulatore</h1>'))
  }
})

if (process.env.NODE_ENV !== 'test') {
  server.listen(PORT, () => console.log(`Simulatore di pagamento su http://localhost:${PORT} (notifiche a ${NOTIFY_URL})`))
}
