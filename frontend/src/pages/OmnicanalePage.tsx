import { useEffect, useState } from 'react'
import { DEMO } from '../api/client'
import {
  getKpiChannel,
  getKpiFunnel,
  getKpiHourly,
  type Canale,
  type ChannelReport,
  type FunnelReport,
  type HourlyKpi,
  type Periodo,
} from '../api/retail'
import ConfrontoCanali from '../components/ConfrontoCanali'
import FormulaFattori from '../components/FormulaFattori'
import FunnelOnline from '../components/FunnelOnline'
import OrarioChart from '../components/OrarioChart'
import PeriodFilter from '../components/PeriodFilter'
import { formatData } from '../utils/format'

// Ogni quanto ricaricare i dati: una vendita fatta in cassa o online compare entro questo intervallo
const INTERVALLO_MS = 30_000

const CANALI: { valore: Canale; etichetta: string }[] = [
  { valore: '', etichetta: 'Tutti i canali' },
  { valore: 'STORE', etichetta: 'Negozio' },
  { valore: 'ONLINE', etichetta: 'Online' },
]

interface DatiOmnicanale {
  canali: ChannelReport
  funnel: FunnelReport
  ore: HourlyKpi[]
}

export default function OmnicanalePage() {
  const [periodo, setPeriodo] = useState<Periodo>({ from: '', to: '' })
  const [canale, setCanale] = useState<Canale>('')
  // cresce di 1 a ogni aggiornamento automatico: è una dipendenza dell'effetto che carica i dati
  const [versione, setVersione] = useState(0)
  const [automatico, setAutomatico] = useState(true)
  const [dati, setDati] = useState<DatiOmnicanale | null>(null)
  const [aggiornatoAlle, setAggiornatoAlle] = useState<Date | null>(null)
  const [caricamento, setCaricamento] = useState(true)
  const [errore, setErrore] = useState<string | null>(null)

  // Filtri cambiati dall'utente: mostra "Caricamento" (l'aggiornamento automatico invece no)
  function applicaPeriodo(nuovo: Periodo) {
    setCaricamento(true)
    setErrore(null)
    setPeriodo(nuovo)
  }
  function applicaCanale(nuovo: Canale) {
    setCaricamento(true)
    setErrore(null)
    setCanale(nuovo)
  }

  // Carica i tre endpoint insieme; si riesegue se cambiano periodo, canale o versione
  useEffect(() => {
    if (DEMO) return
    let annullato = false
    Promise.all([getKpiChannel(periodo, canale), getKpiFunnel(periodo), getKpiHourly(periodo, canale)])
      .then(([canali, funnel, ore]) => {
        if (annullato) return
        setDati({ canali, funnel, ore })
        setAggiornatoAlle(new Date())
        setErrore(null)
      })
      .catch((e: Error) => {
        if (!annullato) setErrore(e.message)
      })
      .finally(() => {
        if (!annullato) setCaricamento(false)
      })
    return () => {
      annullato = true
    }
  }, [periodo, canale, versione])

  // Timer dell'aggiornamento automatico. Con la scheda del browser nascosta non chiede nulla al server.
  useEffect(() => {
    if (DEMO || !automatico) return
    const timer = setInterval(() => {
      if (!document.hidden) setVersione((v) => v + 1)
    }, INTERVALLO_MS)
    return () => clearInterval(timer)
  }, [automatico])

  if (DEMO) {
    return (
      <section>
        <h1>KPI omnicanale</h1>
        <p>Questa pagina legge i dati in tempo reale dal backend e non fa parte della demo statica.</p>
      </section>
    )
  }

  return (
    <section>
      <h1>KPI omnicanale</h1>
      <PeriodFilter onApplica={applicaPeriodo} />

      <div className="filtro">
        {CANALI.map((c) => (
          <button
            key={c.valore || 'tutti'}
            className={c.valore === canale ? 'attiva' : ''}
            onClick={() => applicaCanale(c.valore)}
          >
            {c.etichetta}
          </button>
        ))}
        <label className="spunta">
          <input type="checkbox" checked={automatico} onChange={(e) => setAutomatico(e.target.checked)} />
          Aggiorna ogni 30 secondi
        </label>
      </div>

      {errore && <p className="errore">{errore}</p>}
      {caricamento && <p>Caricamento in corso...</p>}

      {dati && !caricamento && (
        <>
          <p className="periodo">
            Periodo analizzato: {formatData(dati.canali.from)} – {formatData(dati.canali.to)}
            {aggiornatoAlle && <> · dati aggiornati alle {aggiornatoAlle.toLocaleTimeString('it-IT')}</>}
          </p>

          <h2>La formula del fatturato</h2>
          {dati.canali.channels.map((k) => (
            <FormulaFattori key={k.channel} kpi={k} />
          ))}

          <h2>Indicatori per canale</h2>
          <ConfrontoCanali report={dati.canali} />

          {canale !== 'STORE' && (
            <>
              <h2>Funnel online</h2>
              <FunnelOnline funnel={dati.funnel} />
            </>
          )}

          <h2>Scontrini e conversione per ora</h2>
          <OrarioChart ore={dati.ore} conConversione={canale !== 'ONLINE'} />
          {canale !== 'ONLINE' && (
            <p className="nota-grafico">
              La conversione per ora è solo del negozio fisico: il negozio online registra le sessioni per giorno,
              non per ora.
            </p>
          )}
        </>
      )}
    </section>
  )
}
