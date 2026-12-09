import { useEffect, useState } from 'react'
import { Link, useSearchParams } from 'react-router'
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
import { haRuolo, RUOLI_ASSISTENTE, useUtente } from '../api/utente'
import PrevisioniChart, { type PuntoPrevisione } from '../components/PrevisioniChart'
import { formatData, formatEuro, formatNumero, formatPercent } from '../utils/format'
import {
  MAX_RIGHE,
  SOGLIA_PREDEFINITA,
  SOGLIE_SCELTA,
  oltreSoglia,
  righeDeiGiorni,
  soloOltreSoglia,
  ultimiGiorniCompleti,
} from '../utils/previsioni'

const MISURE: { valore: Misura; etichetta: string }[] = [
  { valore: 'vendite', etichetta: 'Vendite' },
  { valore: 'ingressi', etichetta: 'Ingressi' },
]

type Modo = 'evidenzia' | 'solo'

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
  const [parametri] = useSearchParams()
  const ventotto = parametri.get('vista') === '28-giorni'
  const [misura, setMisura] = useState<Misura>('vendite')
  const [negozio, setNegozio] = useState('')
  const [soglie, setSoglie] = useState<Record<Misura, number>>({ ...SOGLIA_PREDEFINITA })
  const [modo, setModo] = useState<Modo>('evidenzia')
  const [versione, setVersione] = useState(0)
  const [dati, setDati] = useState<{ misura: Misura; report: ForecastReport } | null>(null)
  const [anomalie, setAnomalie] = useState<{ misura: Misura; soglia: number; report: AnomalyReport } | null>(null)
  const [errore, setErrore] = useState<string | null>(null)
  const [calcolo, setCalcolo] = useState(false)
  const soglia = soglie[misura]

  useEffect(() => {
    if (DEMO) return
    let annullato = false
    getForecast(misura)
      .then((report) => {
        if (annullato) return
        setDati({ misura, report })
        setErrore(null)
      })
      .catch((e: Error) => {
        if (!annullato) setErrore(e.message)
      })
    return () => {
      annullato = true
    }
  }, [misura, versione])

  // L'elenco degli ultimi 28 giorni si chiede al server, con la soglia scelta, solo quando si apre quella vista
  useEffect(() => {
    if (DEMO || !ventotto) return
    let annullato = false
    getAnomalies(misura, soglia)
      .then((report) => {
        if (annullato) return
        setAnomalie({ misura, soglia, report })
        setErrore(null)
      })
      .catch((e: Error) => {
        if (!annullato) setErrore(e.message)
      })
    return () => {
      annullato = true
    }
  }, [ventotto, misura, soglia, versione])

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

  // Ultimi due giorni completi di tutti i negozi fisici (il canale online non è in questa pagina)
  const giorni = ultimiGiorniCompleti(righe)
  const righeGiorni = righeDeiGiorni(righe, giorni)
  const confronti = righeGiorni.filter((r) => r.deviationPercent !== null).length
  const sopra = righeGiorni.filter((r) => oltreSoglia(r, soglia)).length
  const soloSopra = soloOltreSoglia(righeGiorni, soglia)
  const visibili = modo === 'solo' ? soloSopra.righe : righeGiorni
  const anomaliePronte =
    anomalie && anomalie.misura === misura && anomalie.soglia === soglia ? anomalie.report : null

  const selettoreSoglia = (
    <label>
      Soglia di scostamento
      <select
        className="form-select w-auto"
        value={soglia}
        onChange={(e) => setSoglie((s) => ({ ...s, [misura]: Number(e.target.value) }))}
      >
        {SOGLIE_SCELTA.map((v) => (
          <option key={v} value={v}>
            {v} %{v === SOGLIA_PREDEFINITA[misura] ? ' (predefinita)' : ''}
          </option>
        ))}
      </select>
    </label>
  )

  return (
    <section>
      <h1>Previsioni</h1>

      <div className="filtro">
        {MISURE.map((m) => (
          <button key={m.valore} className={m.valore === misura ? 'attiva' : ''} onClick={() => setMisura(m.valore)}>
            {m.etichetta}
          </button>
        ))}
        <select
          className="form-select w-auto"
          aria-label="Negozio (andamento e giorno per giorno)"
          value={negozio}
          onChange={(e) => setNegozio(e.target.value)}
        >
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

          {!ventotto && (
            <>
              <h2>Ultimi due giorni completi</h2>
              <p className="periodo">
                {giorni.length === 0
                  ? 'Nessun giorno con il consuntivo di tutti i negozi.'
                  : `${[...giorni].reverse().map(formatData).join(' e ')} · negozi fisici · ${formatNumero(sopra)} su ${formatNumero(confronti)} confronti oltre il ${soglia}%.`}
              </p>
              <div className="filtro">
                {selettoreSoglia}
                <button className={modo === 'evidenzia' ? 'attiva' : ''} onClick={() => setModo('evidenzia')}>
                  Tutti, con evidenza
                </button>
                <button className={modo === 'solo' ? 'attiva' : ''} onClick={() => setModo('solo')}>
                  Solo oltre la soglia
                </button>
              </div>
              {giorni.length > 0 && visibili.length === 0 && (
                <p>Nessun negozio supera il {soglia}% nei due giorni.</p>
              )}
              {visibili.length > 0 && <Tabella righe={visibili} formato={formato} soglia={soglia} />}
              {modo === 'solo' && soloSopra.totale > MAX_RIGHE && (
                <p className="nota-grafico">
                  Mostrate le prime {MAX_RIGHE} per scostamento, su {formatNumero(soloSopra.totale)} oltre la soglia.
                </p>
              )}
              <p className="nota-grafico">
                Scostamento = (consuntivo − previsto) ÷ previsto. Una soglia bassa segnala anche la normale
                variabilità: i valori predefiniti sono il 25% per le vendite e il 20% per gli ingressi.
                {haRuolo(utente, RUOLI_ASSISTENTE) && (
                  <>
                    {' '}
                    Per un'analisi più dettagliata <Link to="/assistente">chiedi all'assistente</Link>.
                  </>
                )}
              </p>
              <p>
                <Link to={{ search: '?vista=28-giorni' }}>Ultimi 28 giorni</Link>
              </p>
            </>
          )}

          {ventotto && (
            <>
              <h2>Scostamenti oltre il {soglia}% negli ultimi 28 giorni</h2>
              <p>
                <Link to={{ search: '' }}>← Ultimi due giorni</Link>
              </p>
              <div className="filtro">{selettoreSoglia}</div>
              {!anomaliePronte && !errore && <p>Caricamento in corso...</p>}
              {anomaliePronte && (
                <>
                  <p className="periodo">
                    Dal {formatData(anomaliePronte.from)} al {formatData(anomaliePronte.to)}:{' '}
                    {formatNumero(anomaliePronte.rows.length)} su {formatNumero(anomaliePronte.comparedRows)} confronti
                    fra previsto e consuntivo.
                  </p>
                  {anomaliePronte.rows.length > 0 && (
                    <Tabella
                      righe={anomaliePronte.rows.filter((r) => !negozio || r.storeCode === negozio)}
                      formato={formato}
                    />
                  )}
                </>
              )}
            </>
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

/** soglia: se c'è, le righe che la superano si evidenziano (due giorni); senza, nessuna evidenza (elenchi già filtrati). */
function Tabella({
  righe,
  formato,
  soglia,
}: {
  righe: ForecastRow[]
  formato: (v: number) => string
  soglia?: number
}) {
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
          {righe.map((r) => {
            const evidenziata = soglia !== undefined && oltreSoglia(r, soglia)
            return (
              <tr key={`${r.date}-${r.storeCode}-${r.measure}`} className={evidenziata ? 'sopra-soglia' : undefined}>
                <td>{formatData(r.date)}</td>
                <td>
                  {r.storeCode} <span className="text-secondary">{r.storeName}</span>
                </td>
                <td className="text-end">{formato(r.forecast)}</td>
                <td>
                  {r.forecastSource}
                  {r.runType === 'RICOSTRUITA' && ' (ricostruita)'}
                </td>
                <td>{meteoDi(r)}</td>
                <td className="text-end">{r.actual === null ? '–' : formato(r.actual)}</td>
                <td className={evidenziata ? 'text-end fw-bold' : 'text-end'} title={evidenziata ? 'Oltre la soglia' : undefined}>
                  {r.deviationPercent === null ? '–' : formatPercent(r.deviationPercent)}
                </td>
              </tr>
            )
          })}
        </tbody>
      </table>
    </div>
  )
}
