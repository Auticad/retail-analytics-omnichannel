import { useEffect, useRef, useState } from 'react'
import { getCheckout, type CheckoutResponse } from '../api/retail'
import { urlTerminale } from '../api/terminale'
import { formatEuro } from '../utils/format'
import CheckoutSummary from './CheckoutSummary'

const INTERVALLO_MS = 1000
const LETTURE_DI_FILA_FALLITE = 5 // poi si smette di insistere e si dice all'operatore che cosa guardare
const LETTURE_MASSIME = 150 // due minuti e mezzo: oltre la scadenza di 90 secondi il server risponde EXPIRED

interface Props {
  iniziale: CheckoutResponse
  // Secondi che restano alla scadenza se la richiesta è appena partita; null se non si sa (cassa ricaricata)
  secondiIniziali: number | null
  onPagato: (checkout: CheckoutResponse) => void
  onChiudi: () => void
}

const minutiSecondi = (secondi: number) => `${Math.floor(secondi / 60)}:${String(secondi % 60).padStart(2, '0')}`

// Schermata della cassa mentre il cliente paga sul terminale. Rilegge lo stato del carrello ogni secondo
// (GET /shop/checkouts/{id}: è anche ciò che fa scadere il carrello dopo i 90 secondi). Carta e PIN non passano di qui.
export default function PagamentoPos({ iniziale, secondiIniziali, onPagato, onChiudi }: Props) {
  const [checkout, setCheckout] = useState(iniziale)
  const [problema, setProblema] = useState<string | null>(null)
  const [adesso, setAdesso] = useState(() => Date.now())
  // La scadenza si misura dall'orologio di questo browser, non da expiresAt: il server può avere un altro fuso orario
  const [scadenza] = useState(() => (secondiIniziali === null ? null : Date.now() + secondiIniziali * 1000))
  const inAttesa = checkout.status === 'PENDING'
  const id = checkout.id
  // L'ultima versione di onPagato: la lettura dello stato non deve ripartire a ogni disegno della cassa
  const alPagamento = useRef(onPagato)
  useEffect(() => {
    alPagamento.current = onPagato
  })

  useEffect(() => {
    if (!inAttesa) return
    let annullato = false
    let timer: ReturnType<typeof setTimeout> | undefined
    let fallite = 0
    let letture = 0

    const leggi = () => {
      letture += 1
      getCheckout(id)
        .then((dati) => {
          if (annullato) return
          fallite = 0
          setProblema(null)
          setCheckout(dati)
          if (dati.status === 'PAID') alPagamento.current(dati)
          else if (dati.status === 'PENDING') {
            if (letture < LETTURE_MASSIME) timer = setTimeout(leggi, INTERVALLO_MS)
            else setProblema('Lo stato del pagamento non si aggiorna: ricarica la pagina o controlla il terminale.')
          }
        })
        .catch((e: Error) => {
          if (annullato) return
          fallite += 1
          setProblema(e.message)
          if (fallite < LETTURE_DI_FILA_FALLITE) timer = setTimeout(leggi, 2 * INTERVALLO_MS)
        })
    }
    timer = setTimeout(leggi, INTERVALLO_MS)
    return () => {
      annullato = true
      clearTimeout(timer)
    }
  }, [id, inAttesa])

  useEffect(() => {
    if (!inAttesa || scadenza === null) return
    const timer = setInterval(() => setAdesso(Date.now()), 500)
    return () => clearInterval(timer)
  }, [inAttesa, scadenza])

  const rimanenti = scadenza === null ? null : Math.max(0, Math.ceil((scadenza - adesso) / 1000))
  const terminale = checkout.terminalCode

  return (
    <section className="scheda">
      <h1>Pagamento con POS</h1>
      <p className="periodo">
        {checkout.storeCode} · terminale {terminale} · {formatEuro(checkout.totalAmount, true)}
      </p>

      {inAttesa && (
        <div role="status">
          <h2>In attesa del terminale</h2>
          <p>
            Il cliente paga sul terminale {terminale}: carta e PIN si inseriscono lì e questa pagina non li vede.{' '}
            {rimanenti === null
              ? 'La richiesta vale 90 secondi dall’invio.'
              : `Tempo residuo circa ${minutiSecondi(rimanenti)}.`}
          </p>
          <p>
            <a href={urlTerminale()} target="_blank" rel="noopener noreferrer">
              Apri il terminale
            </a>{' '}
            <span className="periodo">(si apre in una nuova scheda)</span>
          </p>
          <p className="periodo">
            Per annullare usa «Annulla» sul terminale. Se nessuno risponde, il carrello scade da solo e non viene
            registrata nessuna vendita.
          </p>
          {problema && <p className="errore">{problema}</p>}
        </div>
      )}

      {checkout.status === 'DECLINED' && (
        <div role="status">
          <h2 className="sotto">Pagamento rifiutato</h2>
          <p>{checkout.declineReason ?? 'Il terminale non ha approvato il pagamento.'} Nessuna vendita è stata registrata.</p>
        </div>
      )}
      {checkout.status === 'CANCELLED' && (
        <div role="status">
          <h2 className="sotto">Pagamento annullato</h2>
          <p>L’operazione è stata annullata sul terminale. Nessuna vendita è stata registrata.</p>
        </div>
      )}
      {checkout.status === 'EXPIRED' && (
        <div role="status">
          <h2 className="sotto">Tempo scaduto</h2>
          <p>
            Il pagamento non è stato completato entro 90 secondi. Nessuna vendita è stata registrata: se sul terminale
            risulta un’autorizzazione, va stornata.
          </p>
        </div>
      )}

      <CheckoutSummary checkout={checkout} />

      {!inAttesa && (
        <div className="azioni">
          <button type="button" onClick={onChiudi}>
            Torna alla cassa
          </button>
        </div>
      )}
    </section>
  )
}
