import { useEffect, useState } from 'react'
import { DEMO } from '../api/client'
import {
  calculateForecast,
  getAnomalies,
  getForecast,
  type AnomalyReport,
  type ForecastReport,
  type ForecastRow,
  type Misura,
} from '../api/retail'
import { haRuolo, useUtente } from '../api/utente'
import PrevisioniChart, { type PuntoPrevisione } from '../components/PrevisioniChart'
import { formatData, formatEuro, formatNumero, formatPercent } from '../utils/format'

const MISURE: { valore: Misura; etichetta: string }[] = [
  { valore: 'vendite', etichetta: 'Vendite' },
  { valore: 'ingressi', etichetta: 'Ingressi' },
]

/** Somma i negozi per giorno. Il consuntivo si mostra solo se c'è per tutte le righe del giorno. */
function perGiorno(righe: ForecastRow[]): PuntoPrevisione[] {
  const giorni = new Map<string, PuntoPrevisione>()
  for (const r of righe) {
    const g = giorni.get(r.date) ?? { data: r.date, previsto: 0, consuntivo: 0 }
    g.previsto += r.forecast
    g.consuntivo = g.consuntivo === null || r.actual === null ? null : g.consuntivo + r.actual
    giorni.set(r.date, g)
  }
  return [...giorni.values()].sort((a, b) => a.data.localeCompare(b.data))
}

/** Il meteo che entra nel numero mostrato: il riferimento stagionale non lo usa. */
function meteoDi(r: ForecastRow): string {
  if (r.forecastSource === 'riferimento' || r.weatherSource === null) return 'senza meteo'
  return r.weatherSource === 'OPEN-METEO' ? 'Open-Meteo' : 'sintetico'
}

export default function PrevisioniPage() {
  const utente = useUtente()
  const [misura, setMisura] = useState<Misura>('vendite')
  const [negozio, setNegozio] = useState('')
  const [versione, setVersione] = useState(0)
  const [dati, setDati] = useState<{ misura: Misura; report: ForecastReport; anomalie: AnomalyReport } | null>(null)
  const [errore, setErrore] = useState<string | null>(null)
  const [calcolo, setCalcolo] = useState(false)

  useEffect(() => {
    if (DEMO) return
    let annullato = false
    Promise.all([getForecast(misura), getAnomalies(misura)])
      .then(([report, anomalie]) => {
        if (annullato) return
        setDati({ misura, report, anomalie })
        setErrore(null)
      })
      .catch((e: Error) => {
        if (!annullato) setErrore(e.message)
      })
    return () => {
      annullato = true
    }
  }, [misura, versione])

  function calcola() {
    setCalcolo(true)
    setErrore(null)
    calculateForecast()
      .then(() => setVersione((v) => v + 1))
      .catch((e: Error) => setErrore(e.message))
      .finally(() => setCalcolo(false))
  }

  if (DEMO) {
    return (
      <section>
        <h1>Previsioni</h1>
        <p>Questa pagina legge le previsioni calcolate dal backend e non fa parte della demo statica.</p>
      </section>
    )
  }

  const pronti = dati && dati.misura === misura ? dati : null
  const formato = misura === 'vendite' ? (v: number) => formatEuro(v) : (v: number) => formatNumero(Math.round(v))
  const calcolato = pronti?.report.lastRun ?? null
  const righe = pronti?.report.rows ?? []
  const negozi = [...new Map(righe.map((r) => [r.storeCode, r.storeName])).entries()].sort(([a], [b]) =>
    a.localeCompare(b),
  )
  const scelte = negozio ? righe.filter((r) => r.storeCode === negozio) : righe
  const ricostruiti = scelte.filter((r) => r.runType === 'RICOSTRUITA').map((r) => r.date).sort()
  const dalModello = scelte.filter((r) => r.forecastSource === 'modello').length

  return (
    <section>
      <h1>Previsioni</h1>

      <div className="filtro">
        {MISURE.map((m) => (
          <button key={m.valore} className={m.valore === misura ? 'attiva' : ''} onClick={() => setMisura(m.valore)}>
            {m.etichetta}
          </button>
        ))}
        <select className="form-select w-auto" aria-label="Negozio" value={negozio} onChange={(e) => setNegozio(e.target.value)}>
          <option value="">Tutti i negozi</option>
          {negozi.map(([codice, nome]) => (
            <option key={codice} value={codice}>
              {codice} · {nome}
            </option>
          ))}
        </select>
        {haRuolo(utente, ['ADMIN']) && (
          <button onClick={calcola} disabled={calcolo}>
            {calcolo ? 'Calcolo in corso...' : 'Calcola previsioni ora'}
          </button>
        )}
      </div>

      {errore && <p className="errore">{errore}</p>}
      {!pronti && !errore && <p>Caricamento in corso...</p>}

      {pronti && !calcolato && (
        <p>Nessuna previsione calcolata: parte da sola dopo l'import serale, oppure con il pulsante (ruolo ADMIN).</p>
      )}

      {pronti && calcolato && (
        <>
          <p className="periodo">
            Ultimo calcolo: {formatData(calcolato.calculatedAt.slice(0, 10))} alle {calcolato.calculatedAt.slice(11, 16)},
            dati completi fino al {formatData(calcolato.originDate)}.
          </p>
          <div className="alert alert-info" role="status">
            {calcolato.weatherNote}
            {calcolato.serving === 'NON_DISPONIBILE' &&
              ' · TensorFlow Serving non raggiungibile: dove manca il modello il previsto è il riferimento stagionale'}
          </div>

          <PrevisioniChart punti={perGiorno(scelte)} ultimoGiorno={calcolato.originDate} formato={formato} />
          <p className="nota-grafico">
            Previsto dal modello in {formatNumero(dalModello)} righe su {formatNumero(scelte.length)}; nelle altre è il
            riferimento stagionale, che non usa il meteo: dove il modello non ha fatto meglio sulle 8 settimane di prova,
            nei giorni di chiusura o con confronti a zero, e quando TensorFlow Serving non risponde.
            {ricostruiti.length > 0 && (
              <>
                {' '}
                I giorni dal {formatData(ricostruiti[0])} al {formatData(ricostruiti[ricostruiti.length - 1])} contengono
                previsioni ricostruite a posteriori.
              </>
            )}{' '}
            Dati meteo:{' '}
            <a href="https://open-meteo.com/" target="_blank" rel="noreferrer">
              Open-Meteo.com
            </a>{' '}
            (licenza{' '}
            <a href="https://creativecommons.org/licenses/by/4.0/" target="_blank" rel="noreferrer">
              CC BY 4.0
            </a>
            ). Il meteo storico del progetto è sintetico.
          </p>

          <h2>Scostamenti oltre il {pronti.anomalie.thresholdPercent}%</h2>
          <p className="periodo">
            Dal {formatData(pronti.anomalie.from)} al {formatData(pronti.anomalie.to)}:{' '}
            {formatNumero(pronti.anomalie.rows.length)} su {formatNumero(pronti.anomalie.comparedRows)} confronti fra
            previsto e consuntivo.
          </p>
          {pronti.anomalie.rows.length > 0 && (
            <Tabella righe={pronti.anomalie.rows.filter((r) => !negozio || r.storeCode === negozio)} formato={formato} />
          )}

          {negozio && (
            <>
              <h2>Giorno per giorno: {negozio}</h2>
              <Tabella righe={scelte} formato={formato} />
            </>
          )}
        </>
      )}
    </section>
  )
}

function Tabella({ righe, formato }: { righe: ForecastRow[]; formato: (v: number) => string }) {
  return (
    <div className="table-responsive card">
      <table className="table table-vcenter card-table">
        <thead>
          <tr>
            <th>Giorno</th>
            <th>Negozio</th>
            <th className="text-end">Previsto</th>
            <th>Origine</th>
            <th>Meteo nel previsto</th>
            <th className="text-end">Consuntivo</th>
            <th className="text-end">Scostamento</th>
          </tr>
        </thead>
        <tbody>
          {righe.map((r) => (
            <tr key={`${r.date}-${r.storeCode}-${r.measure}`}>
              <td>{formatData(r.date)}</td>
              <td>{r.storeCode}</td>
              <td className="text-end">{formato(r.forecast)}</td>
              <td>
                {r.forecastSource}
                {r.runType === 'RICOSTRUITA' && ' (ricostruita)'}
              </td>
              <td>{meteoDi(r)}</td>
              <td className="text-end">{r.actual === null ? '–' : formato(r.actual)}</td>
              <td className="text-end">{r.deviationPercent === null ? '–' : formatPercent(r.deviationPercent)}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
