import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
import { getCheckout, type CheckoutResponse } from '../api/retail'
import CheckoutSummary from '../components/CheckoutSummary'

const TENTATIVI = 20
const INTERVALLO_MS = 1500

// Pagina di ritorno dal simulatore: la notifica server-to-server può arrivare un istante dopo il browser,
// quindi lo stato si rilegge finché resta PENDING (al massimo 30 secondi).
export default function ShopResultPage() {
  const [parametri] = useSearchParams()
  const id = parametri.get('checkout')
  const [checkout, setCheckout] = useState<CheckoutResponse | null>(null)
  const [errore, setErrore] = useState<string | null>(null)
  const [scaduto, setScaduto] = useState(false)

  useEffect(() => {
    if (!id) return
    let annullato = false
    let tentativi = 0
    let timer: ReturnType<typeof setTimeout> | undefined

    const leggi = () => {
      getCheckout(id)
        .then((dati) => {
          if (annullato) return
          setCheckout(dati)
          tentativi += 1
          if (dati.status === 'PENDING') {
            if (tentativi < TENTATIVI) timer = setTimeout(leggi, INTERVALLO_MS)
            else setScaduto(true)
          }
        })
        .catch((e: Error) => {
          if (!annullato) setErrore(e.message)
        })
    }
    leggi()
    return () => {
      annullato = true
      clearTimeout(timer)
    }
  }, [id])

  if (!id) return <p className="errore">Manca il riferimento dell'ordine.</p>
  if (errore) return <p className="errore">{errore}</p>
  if (!checkout) return <p>Verifica del pagamento...</p>

  return (
    <section className="scheda">
      {checkout.status === 'PAID' && (
        <>
          <h1>Pagamento approvato</h1>
          <p className="periodo">
            {checkout.channel === 'ONLINE' ? 'Ordine' : 'Scontrino'} {checkout.transactionNumber} · {checkout.storeCode}
          </p>
        </>
      )}
      {checkout.status === 'DECLINED' && (
        <>
          <h1 className="sotto">Pagamento rifiutato</h1>
          <p>{checkout.declineReason ?? 'Il pagamento non è andato a buon fine.'} Nessuna vendita è stata registrata.</p>
        </>
      )}
      {checkout.status === 'PENDING' && (
        <>
          <h1>In attesa dell'esito</h1>
          <p className="periodo">
            {scaduto
              ? "L'esito non è arrivato: il simulatore raggiunge il backend? Controlla i log del container retail-payment-sim."
              : 'Il simulatore sta comunicando l’esito al negozio...'}
          </p>
          {checkout.paymentUrl && <a href={checkout.paymentUrl}>Torna alla pagina di pagamento</a>}
        </>
      )}
      <CheckoutSummary checkout={checkout} />
      <div className="azioni">
        <Link to="/shop">Nuova vendita</Link>
      </div>
    </section>
  )
}
