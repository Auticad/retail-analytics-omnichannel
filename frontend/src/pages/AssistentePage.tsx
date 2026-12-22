import { useRef, useState, type FormEvent } from 'react'
import { DEMO } from '../api/client'
import {
  askAssistant,
  getDailySummary,
  type AskResponse,
  type AssistantMode,
  type DailySummaryResponse,
} from '../api/retail'
import RispostaMarkdown from '../components/RispostaMarkdown'
import { useDettatura } from '../utils/useDettatura'
import { formatData } from '../utils/format'

// Domande di partenza: coprono riepilogo, negozi, canali, orari, prodotti e funnel (fase 11, prova delle 20 domande)
const ESEMPI_KPI = [
  'Qual è stato il fatturato di ieri?',
  'Quale negozio ha fatturato di più questo mese?',
  "Confronta negozi fisici e online nell'ultima settimana",
  'In che fascia oraria si vende di più in negozio a novembre?',
  'Quali sono i 5 prodotti con il fatturato più alto a novembre?',
  "Com'è andato il funnel online la settimana scorsa?",
]

// Modalità Esteso (1/12): domande da consulente di retail analytics, sul modello del documento SPRINGAI-TENSORFLOW
const ESEMPI_ESTESI = [
  'Quali taglie della categoria Running sono in rottura a MI01 e cosa riassortiresti per prime?',
  'Dove abbiamo le eccedenze maggiori e come imposteresti gli sconti di fine stagione?',
  'Quali categorie e taglie hanno più resi online a novembre, e per quale motivo?',
  'Nel canale online di riferimento TheLook, quale fonte di traffico converte meglio e quali clienti rendono di più?',
  'Come potremmo prevedere quante unità per taglia venderemo nelle prossime 4 settimane?',
  'Per prevedere le vendite giornaliere conviene una rete LSTM, una GRU o un Temporal Fusion Transformer?',
]

// Fase 15: chat di prova con fonti esterne. Meteo (fino a 7 giorni), date dei saldi e, dalla 15-bis, indice Istat
// delle vendite al dettaglio; il resto è «dato non disponibile».
const ESEMPI_WEB = [
  'Che tempo farà a Mantova nei prossimi 3 giorni?',
  'Quando iniziano i prossimi saldi?',
  "Come sta andando il mercato dell'abbigliamento in Italia secondo l'Istat?",
  'Domani piove a Milano? Come potrebbe cambiare il traffico nei negozi?',
  'Qual è il colore più cercato questa stagione?',
  'Che tempo farà a Lisbona tra 10 giorni?',
]

const MODALITA: Record<AssistantMode, { etichetta: string; descrizione: string; esempio: string; attesa: string }> = {
  KPI: {
    etichetta: 'Solo KPI',
    descrizione: 'Risposte brevi sui dati della catena: vendite, negozi, prodotti, canali e orari.',
    esempio: 'Per esempio: quale negozio ha fatturato di più ieri?',
    attesa: 'Sto leggendo i KPI...',
  },
  ESTESO: {
    etichetta: 'Esteso',
    descrizione:
      'Consulente di retail analytics: in più legge vendite per taglia, giacenze, resi e il canale online di ' +
      'riferimento TheLook, e propone riassortimenti, sconti e analisi. I numeri restano quelli degli strumenti; ' +
      'le risposte sono più lunghe e costano di più.',
    esempio: 'Per esempio: quali taglie sono in rottura a MI01 e cosa riassortiresti?',
    attesa: 'Sto ragionando sui dati e sui metodi...',
  },
  WEB: {
    etichetta: 'Fonti esterne (prova)',
    descrizione:
      "Chat di prova: oltre ai KPI può consultare il meteo di una località, l'indice Istat delle vendite al dettaglio " +
      'e dare la data indicativa dei saldi. ' +
      'Vedi i limiti qui sotto.',
    esempio: 'Per esempio: che tempo farà a Mantova nei prossimi 3 giorni?',
    attesa: 'Sto consultando le fonti...',
  },
}

const LUNGHEZZA_MASSIMA = 500

// Il testo dettato si aggiunge a quello già scritto, nel limite delle domande
function unisci(partenza: string, parlato: string): string {
  const base = partenza.trimEnd()
  return ((base ? `${base} ` : '') + parlato.trim()).slice(0, LUNGHEZZA_MASSIMA)
}

// Fase 10-bis: immagine PNG della sintesi del giorno, servita dal back-end (stessa origine, cookie di sessione)
const API: string = import.meta.env.VITE_API_URL ?? '/api/v1'
const immagineSintesi = (giorno: string) => `${API}/kpi/daily-snapshot?date=${giorno}`

// Commento: da ieri fino a 30 giorni fa. Deve coincidere con retail.assistant.summary-max-age-days del back-end.
const GIORNI_COMMENTABILI = 30

// Data locale in formato yyyy-MM-dd (toISOString userebbe l'ora UTC e di notte darebbe il giorno sbagliato)
function giornoLocale(giorniFa: number): string {
  const d = new Date()
  d.setDate(d.getDate() - giorniFa)
  const mm = String(d.getMonth() + 1).padStart(2, '0')
  const gg = String(d.getDate()).padStart(2, '0')
  return `${d.getFullYear()}-${mm}-${gg}`
}

// Nomi leggibili degli strumenti: dicono da quale pagina o API vengono i numeri
const STRUMENTI: Record<string, string> = {
  calendario: 'calendario',
  riepilogo: 'riepilogo (/kpi/summary)',
  negozi: 'negozi (/kpi/stores)',
  distretti: 'distretti (/kpi/districts)',
  categorie: 'categorie (/kpi/categories)',
  prodotti: 'prodotti (/kpi/top-products)',
  mensile: 'mensile (/kpi/monthly)',
  canali: 'canali (/kpi/channel)',
  funnel: 'funnel (/kpi/funnel)',
  orario: 'orario (/kpi/hourly)',
  meteo: 'meteo (fonte esterna: open-meteo.com)',
  inizioSaldi: 'inizioSaldi (regola interna, nessun sito)',
  indiceVenditeIstat: 'indiceVenditeIstat (fonte esterna: esploradati.istat.it)',
}

export default function AssistentePage() {
  const [modalita, setModalita] = useState<AssistantMode>('KPI')
  const [domanda, setDomanda] = useState('')
  const [risposta, setRisposta] = useState<AskResponse | null>(null)
  const [domandaPosta, setDomandaPosta] = useState('') // la domanda a cui si riferisce la risposta mostrata
  const [inAttesa, setInAttesa] = useState(false)
  const [errore, setErrore] = useState<string | null>(null)
  // Fase 15: il nome utente entra nel registro d'uso della chat di prova solo con questo consenso (spento all'avvio)
  const [consenso, setConsenso] = useState(false)

  // Fase 13 C-1 bis: dettatura. La domanda scritta prima del clic resta in testa, il parlato si aggiunge in coda.
  const partenzaDettatura = useRef('')
  const dettatura = useDettatura((parlato) => setDomanda(unisci(partenzaDettatura.current, parlato)))

  const [giornoCommento, setGiornoCommento] = useState(() => giornoLocale(1))
  const [commento, setCommento] = useState<DailySummaryResponse | null>(null)
  const [commentoInAttesa, setCommentoInAttesa] = useState(false)
  const [erroreCommento, setErroreCommento] = useState<string | null>(null)

  async function chiedi(evento: FormEvent) {
    evento.preventDefault()
    const testo = domanda.trim()
    if (!testo || inAttesa) return
    dettatura.ferma()
    setInAttesa(true)
    setErrore(null)
    setRisposta(null)
    try {
      setRisposta(await askAssistant(testo, modalita, modalita === 'WEB' ? consenso : undefined))
      setDomandaPosta(testo)
      // risposta arrivata: il campo si svuota, così la domanda successiva (anche dettata) non si somma alla precedente.
      // Se la chiamata fallisce il testo resta, per riprovare.
      setDomanda('')
    } catch (e) {
      setErrore((e as Error).message)
    } finally {
      setInAttesa(false)
    }
  }

  function alternaDettatura() {
    if (dettatura.inAscolto) {
      dettatura.ferma()
    } else {
      partenzaDettatura.current = domanda
      dettatura.avvia()
    }
  }

  async function mostraCommento() {
    setCommentoInAttesa(true)
    setErroreCommento(null)
    try {
      setCommento(await getDailySummary(giornoCommento))
    } catch (e) {
      setErroreCommento((e as Error).message)
    } finally {
      setCommentoInAttesa(false)
    }
  }

  if (DEMO) {
    return (
      <section>
        <h1>Assistente KPI</h1>
        <p>L'assistente usa un modello a pagamento e il backend: non fa parte della demo statica.</p>
      </section>
    )
  }

  return (
    <section className="assistente">
      <h1>Assistente KPI</h1>
      <p className="nota-grafico">
        Il modello sceglie quali KPI leggere; i numeri li calcola l'applicazione, con gli stessi servizi delle pagine
        Dashboard e Omnicanale. Ogni domanda è una chiamata a pagamento.
      </p>

      <form className="scheda" onSubmit={(e) => void chiedi(e)}>
        {/* Modalità (1/12): selettore a due posizioni di Tabler; il controllo vero delle regole è nel back-end */}
        <div className="modalita">
          <div className="btn-group" role="group" aria-label="Modalità dell'assistente">
            {(Object.keys(MODALITA) as AssistantMode[]).map((m) => (
              <button
                key={m}
                type="button"
                className={`btn ${modalita === m ? 'btn-primary' : ''}`}
                aria-pressed={modalita === m}
                disabled={inAttesa}
                onClick={() => setModalita(m)}
              >
                {MODALITA[m].etichetta}
              </button>
            ))}
          </div>
          <small className="text-secondary">{MODALITA[modalita].descrizione}</small>
        </div>
        {modalita === 'WEB' && (
          <div className="alert alert-warning" role="note" id="preambolo-web">
            <strong>Chat di prova con fonti esterne.</strong> Che cosa fa e che cosa no:
            <ul className="mb-2">
              <li>
                consulta Open-Meteo (open-meteo.com) per il meteo di una località, da 1 a 7 giorni da oggi, anche
                fuori dai negozi della catena; dati meteo con licenza CC BY 4.0;
              </li>
              <li>
                consulta l'Istat (esploradati.istat.it) per l'indice delle vendite del commercio al dettaglio in
                Italia: abbigliamento, calzature, non alimentare e totale. È un numero indice nazionale (base 2021 =
                100), non euro e non dati della catena, pubblicato con circa due mesi di ritardo; dati Istat con
                licenza CC BY 4.0;
              </li>
              <li>
                le date dei saldi seguono una regola fissa (primo sabato di gennaio e di luglio): sono indicative, non
                ufficiali, e vanno controllate sui siti ufficiali;
              </li>
              <li>
                le altre tendenze di mercato (colori o capi più cercati, mode, prezzi dei concorrenti) non sono
                disponibili: la risposta lo dice, senza inventare;
              </li>
              <li>massimo 20 richieste esterne al giorno per tutta l'applicazione; oltre, la chat risponde solo con i KPI;</li>
              <li>
                nessuna informazione esterna viene salvata sul PC; le fonti consultate compaiono in fondo alla risposta
                come testo da copiare, mai come link cliccabili;
              </li>
              <li>
                un registro d'uso conserva ruolo, modalità, fonti (solo il dominio), strumenti e esito, mai il testo delle
                domande o delle risposte.
              </li>
            </ul>
            <div className="form-check">
              <input
                id="consenso-registro"
                className="form-check-input"
                type="checkbox"
                checked={consenso}
                disabled={inAttesa}
                onChange={(e) => setConsenso(e.target.checked)}
              />
              <label className="form-check-label" htmlFor="consenso-registro">
                Acconsento a registrare il mio nome utente nel registro d'uso (facoltativo: senza, si registra solo il
                ruolo).
              </label>
            </div>
          </div>
        )}
        <label htmlFor="domanda">Domanda</label>
        <textarea
          id="domanda"
          value={domanda}
          maxLength={LUNGHEZZA_MASSIMA}
          readOnly={dettatura.inAscolto}
          placeholder={MODALITA[modalita].esempio}
          onChange={(e) => setDomanda(e.target.value)}
        />
        <div className="esempi">
          {(modalita === 'ESTESO' ? ESEMPI_ESTESI : modalita === 'WEB' ? ESEMPI_WEB : ESEMPI_KPI).map((esempio) => (
            <button key={esempio} type="button" className="link" onClick={() => setDomanda(esempio)}>
              {esempio}
            </button>
          ))}
        </div>
        <div className="azioni">
          <button type="submit" disabled={inAttesa || !domanda.trim()}>
            {inAttesa ? MODALITA[modalita].attesa : 'Chiedi'}
          </button>
          {dettatura.supportata && (
            <button
              type="button"
              className={`btn ${dettatura.inAscolto ? 'btn-danger' : ''}`}
              aria-pressed={dettatura.inAscolto}
              disabled={inAttesa}
              onClick={alternaDettatura}
            >
              {dettatura.inAscolto ? 'Ferma la dettatura' : 'Detta la domanda'}
            </button>
          )}
          <small>
            {domanda.length}/{LUNGHEZZA_MASSIMA}
          </small>
        </div>
        {dettatura.inAscolto && <small className="text-secondary">Sto ascoltando in italiano...</small>}
        {dettatura.errore && <p className="errore">{dettatura.errore}</p>}
        {dettatura.supportata && (
          <small className="text-secondary">
            La dettatura usa il riconoscimento vocale del browser: in Chrome e in Edge l'audio può essere inviato a un
            servizio esterno. Parte solo con il clic sul pulsante e la domanda non viene mai inviata da sola.
          </small>
        )}
      </form>

      {errore && <p className="errore">{errore}</p>}

      {risposta && (
        <div className="scheda">
          <p className="meta-risposta">Domanda: {domandaPosta}</p>
          <RispostaMarkdown testo={risposta.answer} />
          <p className="meta-risposta">
            Modalità: {MODALITA[risposta.mode]?.etichetta ?? risposta.mode}
            {' · '}
            Strumenti usati:{' '}
            {risposta.toolsUsed.length
              ? risposta.toolsUsed.map((s) => STRUMENTI[s] ?? s).join(', ')
              : 'nessuno (la risposta non contiene dati)'}
            {' · '}
            {(risposta.durationMs / 1000).toFixed(1).replace('.', ',')} s
          </p>
        </div>
      )}

      <div className="scheda">
        <h2>Commento del giorno</h2>
        <p className="nota-grafico">
          Lo stesso testo che n8n invia su Telegram dopo il ciclo serale, per un giorno a scelta tra ieri e{' '}
          {GIORNI_COMMENTABILI} giorni fa. Il commento di un giorno si paga una volta: le richieste successive
          restituiscono quello già scritto, finché l'applicazione non viene riavviata. Prima delle 19:00 ieri non ha
          ancora dati: il ciclo serale importa i file del giorno prima.
        </p>
        <div className="azioni">
          <label htmlFor="giorno-commento">Giorno</label>
          <input
            id="giorno-commento"
            type="date"
            value={giornoCommento}
            min={giornoLocale(GIORNI_COMMENTABILI)}
            max={giornoLocale(1)}
            onChange={(e) => setGiornoCommento(e.target.value)}
          />
          <button type="button" onClick={() => void mostraCommento()} disabled={commentoInAttesa || !giornoCommento}>
            {commentoInAttesa ? 'Preparazione...' : 'Mostra il commento'}
          </button>
        </div>
        {erroreCommento && <p className="errore">{erroreCommento}</p>}
        {commento && (
          <>
            <div className="risposta">{commento.text}</div>
            <p className="meta-risposta">
              {formatData(commento.date)} · {commento.source === 'AI' ? 'scritto dal modello, numeri verificati' : 'testo fisso'}
              {commento.note ? ` · ${commento.note}` : ''}
            </p>
            {/* Fase 10-bis: la stessa immagine che n8n invia su Telegram con il commento in didascalia */}
            <img
              className="sintesi"
              src={immagineSintesi(commento.date)}
              alt={`Sintesi del ${formatData(commento.date)}`}
              width={1280}
              height={720}
            />
          </>
        )}
      </div>
    </section>
  )
}
