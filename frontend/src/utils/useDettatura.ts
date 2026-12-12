import { useCallback, useEffect, useRef, useState } from 'react'

// Fase 13 C-1 bis, parte 2: dettatura della domanda con il riconoscimento vocale del browser (Web Speech API).
// Non c'è una libreria: l'API non è nei tipi standard di TypeScript, quindi qui ne descrivo solo la parte usata.
// Disponibilità limitata (Chrome, Edge, Safari; Firefox no) e, in diversi browser, l'audio va a un servizio
// di riconoscimento esterno: per questo si avvia solo con un clic e il testo non viene mai inviato da solo.

interface RisultatoVocale {
  readonly isFinal: boolean
  readonly 0: { readonly transcript: string }
}
interface EventoVocale {
  readonly results: { readonly length: number; readonly [indice: number]: RisultatoVocale }
}
interface ErroreVocale {
  readonly error: string
}
interface Riconoscitore {
  lang: string
  continuous: boolean
  interimResults: boolean
  maxAlternatives: number
  onresult: ((evento: EventoVocale) => void) | null
  onerror: ((evento: ErroreVocale) => void) | null
  onend: (() => void) | null
  start: () => void
  stop: () => void
  abort: () => void
}
type CostruttoreRiconoscitore = new () => Riconoscitore

function trovaCostruttore(): CostruttoreRiconoscitore | null {
  const w = window as unknown as {
    SpeechRecognition?: CostruttoreRiconoscitore
    webkitSpeechRecognition?: CostruttoreRiconoscitore
  }
  return w.SpeechRecognition ?? w.webkitSpeechRecognition ?? null
}

// Messaggi per gli errori del riconoscimento; 'aborted' è una chiusura voluta e non si mostra
const ERRORI: Record<string, string> = {
  'not-allowed': "Il browser non ha consentito l'uso del microfono: abilitalo dall'icona accanto all'indirizzo.",
  'service-not-allowed': 'Il riconoscimento vocale è bloccato da questo browser o dalle sue impostazioni.',
  'audio-capture': 'Nessun microfono trovato.',
  'no-speech': 'Non ho sentito nessuna voce: riprova.',
  network: 'Il servizio di riconoscimento vocale del browser non è raggiungibile.',
  'language-not-supported': 'Il browser non supporta il riconoscimento in italiano.',
}

export interface Dettatura {
  /** false se il browser non offre il riconoscimento vocale: il pulsante non va mostrato */
  supportata: boolean
  inAscolto: boolean
  errore: string | null
  avvia: () => void
  ferma: () => void
}

/**
 * @param alTesto chiamata a ogni aggiornamento con TUTTO il parlato della sessione corrente
 *                (parti definitive e provvisorie); chi la riceve decide dove metterlo
 */
export function useDettatura(alTesto: (parlato: string) => void): Dettatura {
  const [supportata] = useState(() => trovaCostruttore() !== null)
  const [inAscolto, setInAscolto] = useState(false)
  const [errore, setErrore] = useState<string | null>(null)
  const riconoscitore = useRef<Riconoscitore | null>(null)
  const callback = useRef(alTesto)

  useEffect(() => {
    callback.current = alTesto
  })

  const chiudi = useCallback(() => {
    const r = riconoscitore.current
    riconoscitore.current = null
    if (r) {
      r.onresult = null
      r.onerror = null
      r.onend = null
      r.abort()
    }
  }, [])

  // se la pagina viene chiusa mentre il microfono è attivo, lo spegne
  useEffect(() => chiudi, [chiudi])

  const avvia = useCallback(() => {
    const Costruttore = trovaCostruttore()
    if (!Costruttore || riconoscitore.current) return
    const r = new Costruttore()
    r.lang = 'it-IT'
    r.continuous = false
    r.interimResults = true
    r.maxAlternatives = 1
    r.onresult = (evento) => {
      let parlato = ''
      for (let i = 0; i < evento.results.length; i++) parlato += evento.results[i][0].transcript
      callback.current(parlato)
    }
    r.onerror = (evento) => {
      if (evento.error !== 'aborted') setErrore(ERRORI[evento.error] ?? `Errore del riconoscimento vocale (${evento.error}).`)
    }
    r.onend = () => {
      riconoscitore.current = null
      setInAscolto(false)
    }
    setErrore(null)
    riconoscitore.current = r
    try {
      r.start()
      setInAscolto(true)
    } catch {
      riconoscitore.current = null
      setErrore('Non riesco ad avviare il microfono.')
    }
  }, [])

  // stop() lascia finire l'ultima frase: onend arriva da solo
  const ferma = useCallback(() => {
    riconoscitore.current?.stop()
  }, [])

  return { supportata, inAscolto, errore, avvia, ferma }
}
