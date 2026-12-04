// Pagina del terminale POS simulato (fase 12). Nessuna libreria, nessuna risorsa esterna.
// Parla solo con il server che l'ha consegnata (stessa origine): /state, /card, /pin, /cancel.
// Numero della carta e PIN vanno in un POST verso il terminale e non sono scritti né in un indirizzo, né nella
// memoria della pagina oltre il tempo della digitazione. Il backend e la cassa non li ricevono mai.

'use strict'

const $ = (id) => document.getElementById(id)
const LUNGHEZZA_PIN = 4
const NOMI_MODO = { CHIP: 'chip', CONTACTLESS: 'contactless', STRIPE: 'banda' }

let stato = null // ultima risposta di /state
let pin = '' // cifre digitate finché non partono verso il terminale
let inCorso = false // una richiesta al terminale è in volo

// ---------------------------------------------------------------- rete (solo verso il terminale)

async function chiama(metodo, percorso, corpo) {
  const risposta = await fetch(percorso, {
    method: metodo,
    headers: corpo === undefined ? {} : { 'Content-Type': 'application/json' },
    body: corpo === undefined ? undefined : JSON.stringify(corpo),
    cache: 'no-store',
    credentials: 'omit',
    referrerPolicy: 'no-referrer',
  })
  let dati = null
  try {
    dati = await risposta.json()
  } catch {
    dati = null
  }
  return { ok: risposta.ok, status: risposta.status, dati }
}

async function leggiStato() {
  try {
    const r = await chiama('GET', '/state')
    if (r.ok) disegna(r.dati)
    else scollegato()
  } catch {
    scollegato()
  }
}

function scollegato() {
  stato = null
  pin = ''
  imposta({ titolo: 'Terminale non raggiungibile', dettaglio: 'Il server del terminale non risponde.' })
  mostra(false, false)
}

// ---------------------------------------------------------------- disegno dello schermo

const euro = (importo) => Number(importo).toLocaleString('it-IT', { style: 'currency', currency: 'EUR' })

function imposta({ titolo, importo = null, dettaglio = '', tempo = null, classe = '' }) {
  $('titolo').textContent = titolo
  $('importo').textContent = importo ?? ''
  $('importo').hidden = importo === null
  $('dettaglio').textContent = dettaglio
  $('tempo').textContent = tempo ?? ''
  $('tempo').hidden = tempo === null
  $('tempo').classList.toggle('urgente', tempo !== null && stato?.secondsLeft != null && stato.secondsLeft <= 15)
  document.querySelector('.schermo').className = classe ? `schermo ${classe}` : 'schermo'
}

function mostra(carta, tastiera) {
  $('carta').hidden = !carta
  $('pin').hidden = !tastiera
  $('annulla').hidden = !(carta || tastiera)
}

function minutiSecondi(secondi) {
  const s = Math.max(0, secondi)
  return `${Math.floor(s / 60)}:${String(s % 60).padStart(2, '0')}`
}

function disegna(s) {
  const prima = stato?.state
  stato = s
  $('codice').textContent = s.terminal ?? (s.last ? '' : 'in attesa di una richiesta')
  if (s.state !== 'WAITING_PIN') pin = ''
  if (prima !== s.state) $('messaggio').textContent = ''

  if (s.state === 'IDLE') {
    imposta({ titolo: 'Pronto', dettaglio: 'Nessun pagamento in corso. Avvia «Paga con POS» dalla cassa.' })
    mostra(false, false)
    return
  }
  if (s.state === 'WAITING_CARD') {
    imposta({
      titolo: 'Presenta la carta',
      importo: euro(s.amount),
      dettaglio: 'Trascina la carta su un lettore, oppure usa i pulsanti.',
      tempo: `Tempo residuo ${minutiSecondi(s.secondsLeft)}`,
    })
    mostra(true, false)
    return
  }
  if (s.state === 'WAITING_PIN') {
    imposta({
      titolo: 'Digita il PIN',
      importo: euro(s.amount),
      dettaglio: `Lettura ${NOMI_MODO[s.readMode] ?? ''}. Tentativi rimasti: ${s.pinAttemptsLeft}.`,
      tempo: `Tempo residuo ${minutiSecondi(s.secondsLeft)}`,
    })
    disegnaPunti()
    mostra(false, true)
    return
  }
  // RESULT
  const ultimo = s.last ?? {}
  const titoli = { APPROVED: 'Pagamento approvato', DECLINED: 'Pagamento rifiutato', CANCELLED: 'Operazione annullata', EXPIRED: 'Tempo scaduto' }
  const dettagli = [ultimo.declineReason, ultimo.providerReference, ultimo.notice ? `Esito alla cassa: ${ultimo.notice}` : null]
  imposta({
    titolo: titoli[ultimo.outcome] ?? 'Operazione conclusa',
    dettaglio: dettagli.filter(Boolean).join(' · '),
    classe: ultimo.outcome === 'APPROVED' ? 'approvato' : 'negativo',
  })
  mostra(false, false)
}

function disegnaPunti() {
  $('punti').textContent = '●'.repeat(pin.length) + '○'.repeat(LUNGHEZZA_PIN - pin.length)
  $('punti').setAttribute('aria-label', `${pin.length} cifre digitate su ${LUNGHEZZA_PIN}`)
  const ok = document.querySelector('#tastiera .conferma')
  if (ok) ok.disabled = pin.length !== LUNGHEZZA_PIN || inCorso
}

// ---------------------------------------------------------------- carta

function numeroScelto() {
  const scelta = $('numero').value
  return scelta === 'altro' ? $('altro').value : scelta
}

function aggiornaTessera() {
  const cifre = numeroScelto().replace(/\D/g, '')
  $('cifre').textContent = cifre.length >= 4 ? `•••• ${cifre.slice(-4)}` : '•••• ••••'
}

const MESSAGGI_CARTA = {
  READ_FAILED: (d) => `Lettura del chip non riuscita: riprova oppure usa banda o contactless (letture rimaste: ${d.readsLeft}).`,
  INVALID_CARD: () => 'Numero di carta non valido.',
  BAD_READ_MODE: () => 'Modalità di lettura non valida.',
  NO_CARD_EXPECTED: () => 'Il terminale non aspetta una carta.',
}

async function leggiCarta(modo) {
  if (inCorso || stato?.state !== 'WAITING_CARD') return
  inCorso = true
  try {
    const r = await chiama('POST', '/card', { mode: modo, number: numeroScelto() })
    if (r.ok) {
      $('messaggio').textContent = ''
      disegna(r.dati)
    } else {
      const d = r.dati ?? {}
      $('messaggio').textContent = r.status === 403 ? 'Richiesta non ammessa da questo indirizzo.' : (MESSAGGI_CARTA[d.error]?.(d) ?? `Errore ${r.status}.`)
      await leggiStato()
    }
  } catch {
    scollegato()
  } finally {
    inCorso = false
  }
}

// ---------------------------------------------------------------- PIN

function cifra(c) {
  if (inCorso || stato?.state !== 'WAITING_PIN' || pin.length >= LUNGHEZZA_PIN) return
  pin += c
  disegnaPunti()
}

function correggi() {
  if (inCorso || stato?.state !== 'WAITING_PIN') return
  pin = pin.slice(0, -1)
  disegnaPunti()
}

async function inviaPin() {
  if (inCorso || stato?.state !== 'WAITING_PIN' || pin.length !== LUNGHEZZA_PIN) return
  const digitato = pin
  pin = '' // le cifre non restano nella pagina: se il PIN è sbagliato si ricomincia
  disegnaPunti()
  inCorso = true
  try {
    const r = await chiama('POST', '/pin', { pin: digitato })
    if (r.ok) {
      $('messaggio').textContent = ''
      disegna(r.dati)
    } else if (r.dati?.error === 'WRONG_PIN') {
      $('messaggio').textContent = `PIN errato. Tentativi rimasti: ${r.dati.attemptsLeft}.`
      await leggiStato()
    } else {
      $('messaggio').textContent = r.status === 403 ? 'Richiesta non ammessa da questo indirizzo.' : `Errore ${r.status}.`
      await leggiStato()
    }
  } catch {
    scollegato()
  } finally {
    inCorso = false
    disegnaPunti()
  }
}

async function annulla() {
  if (inCorso || (stato?.state !== 'WAITING_CARD' && stato?.state !== 'WAITING_PIN')) return
  inCorso = true
  pin = ''
  try {
    const r = await chiama('POST', '/cancel')
    if (r.ok) disegna(r.dati)
    else await leggiStato()
  } catch {
    scollegato()
  } finally {
    inCorso = false
  }
}

// ---------------------------------------------------------------- collegamenti

function costruisciTastiera() {
  const tastiera = $('tastiera')
  const tasto = (testo, classe, azione, etichetta) => {
    const b = document.createElement('button')
    b.type = 'button'
    b.textContent = testo
    if (classe) b.className = classe
    if (etichetta) b.setAttribute('aria-label', etichetta)
    b.addEventListener('click', azione)
    tastiera.appendChild(b)
  }
  for (const c of '123456789') tasto(c, '', () => cifra(c))
  tasto('⌫', 'correggi', correggi, 'Correggi')
  tasto('0', '', () => cifra('0'))
  tasto('OK', 'conferma', () => void inviaPin(), 'Conferma il PIN')
}

function collega() {
  costruisciTastiera()
  $('annulla').addEventListener('click', () => void annulla())

  for (const b of document.querySelectorAll('[data-leggi]')) {
    b.addEventListener('click', () => void leggiCarta(b.dataset.leggi))
  }

  $('numero').addEventListener('change', () => {
    $('altro').hidden = $('numero').value !== 'altro'
    aggiornaTessera()
  })
  $('altro').addEventListener('input', aggiornaTessera)

  // Carta trascinata su un lettore (il dato trascinato è solo un segnaposto: il numero lo legge la pagina)
  $('tessera').addEventListener('dragstart', (e) => {
    e.dataTransfer.setData('text/plain', 'carta')
    e.dataTransfer.effectAllowed = 'move'
  })
  for (const lettore of document.querySelectorAll('.lettore')) {
    lettore.addEventListener('dragover', (e) => {
      e.preventDefault()
      lettore.classList.add('sopra')
    })
    lettore.addEventListener('dragleave', () => lettore.classList.remove('sopra'))
    lettore.addEventListener('drop', (e) => {
      e.preventDefault()
      lettore.classList.remove('sopra')
      void leggiCarta(lettore.dataset.modo)
    })
  }

  // Tasti rapidi. Dentro un campo di testo contano solo Esc: lettere e cifre sono per il campo.
  document.addEventListener('keydown', (e) => {
    if (e.ctrlKey || e.metaKey || e.altKey) return
    const inCampo = e.target instanceof HTMLInputElement || e.target instanceof HTMLSelectElement
    if (e.key === 'Escape') {
      e.preventDefault()
      void annulla()
      return
    }
    if (inCampo) return
    if (stato?.state === 'WAITING_PIN') {
      if (/^[0-9]$/.test(e.key)) cifra(e.key)
      else if (e.key === 'Backspace') correggi()
      else if (e.key === 'Enter') {
        e.preventDefault()
        void inviaPin()
      }
      return
    }
    if (stato?.state === 'WAITING_CARD') {
      const modo = { c: 'CHIP', t: 'CONTACTLESS', b: 'STRIPE' }[e.key.toLowerCase()]
      if (modo) void leggiCarta(modo)
    }
  })

  aggiornaTessera()
  void leggiStato()
  setInterval(() => void leggiStato(), 1000)
}

collega()
