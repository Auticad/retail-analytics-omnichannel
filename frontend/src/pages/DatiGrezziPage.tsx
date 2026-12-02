import { useEffect, useMemo, useState } from 'react'
import { IconLock } from '@tabler/icons-react'
import { DEMO } from '../api/client'
import { getRawPreview, getRawTables, type RawPreview, type RawTable } from '../api/retail'

// Fase 11-ter: anteprima delle tabelle come in Power Query. Si sceglie una tabella e si vedono le prime righe,
// con tipo e qualità di ogni colonna. I dati personali arrivano già mascherati dal server per il manager.

const RIGHE = [50, 100]
const formato = new Intl.NumberFormat('it-IT')

function chiave(t: RawTable) {
  return `${t.schema}.${t.name}`
}

export default function DatiGrezziPage() {
  const [tabelle, setTabelle] = useState<RawTable[]>([])
  const [scelta, setScelta] = useState('')
  const [righe, setRighe] = useState(100)
  // Ogni risposta ricorda a quale richiesta appartiene: "in caricamento" si ricava dal confronto, senza
  // impostare stato dentro l'effetto, e una risposta arrivata tardi non sovrascrive quella giusta
  const [risultato, setRisultato] = useState<{ richiesta: string; dati: RawPreview } | null>(null)
  const [erroreAnteprima, setErroreAnteprima] = useState<{ richiesta: string; messaggio: string } | null>(null)
  const [errore, setErrore] = useState<string | null>(null)

  useEffect(() => {
    if (DEMO) return
    getRawTables()
      .then((elenco) => {
        setTabelle(elenco)
        if (elenco.length) setScelta(chiave(elenco[0]))
      })
      .catch((e: Error) => setErrore(e.message))
  }, [])

  // Tabelle raggruppate per schema, per il menu
  const perSchema = useMemo(() => {
    const gruppi = new Map<string, RawTable[]>()
    for (const t of tabelle) gruppi.set(t.schema, [...(gruppi.get(t.schema) ?? []), t])
    return [...gruppi.entries()]
  }, [tabelle])

  const tabella = tabelle.find((t) => chiave(t) === scelta)
  const richiesta = tabella ? `${chiave(tabella)}|${righe}` : ''

  useEffect(() => {
    if (!tabella) return
    let annullato = false
    getRawPreview(tabella.schema, tabella.name, righe)
      .then((dati) => {
        if (!annullato) setRisultato({ richiesta, dati })
      })
      .catch((e: Error) => {
        if (!annullato) setErroreAnteprima({ richiesta, messaggio: e.message })
      })
    return () => {
      annullato = true
    }
  }, [tabella, righe, richiesta])

  const anteprima = risultato?.dati ?? null
  const erroreCorrente = erroreAnteprima?.richiesta === richiesta ? erroreAnteprima.messaggio : errore
  const caricamento = richiesta !== '' && risultato?.richiesta !== richiesta && !erroreCorrente

  if (DEMO) {
    return (
      <section>
        <h1>Dati grezzi</h1>
        <p>Nella demo statica non c'è un database: la pagina funziona solo con il progetto completo.</p>
      </section>
    )
  }

  const mascherate = anteprima?.columns.filter((c) => c.masked).length ?? 0

  return (
    <section className="dati-grezzi">
      <h1>Dati grezzi</h1>
      <p className="nota-grafico">
        Le prime righe di ogni tabella, ordinate per chiave, come l'anteprima di Power Query. Sotto ogni colonna il tipo
        e la quota di valori vuoti nelle righe mostrate.
      </p>

      <div className="card mb-3">
        <div className="card-body filtri">
          <label className="form-label mb-0" htmlFor="tabella">
            Tabella
          </label>
          <select id="tabella" className="form-select" value={scelta} onChange={(e) => setScelta(e.target.value)}>
            {perSchema.map(([schema, elenco]) => (
              <optgroup key={schema} label={schema}>
                {elenco.map((t) => (
                  <option key={chiave(t)} value={chiave(t)}>
                    {t.name}
                  </option>
                ))}
              </optgroup>
            ))}
          </select>
          <label className="form-label mb-0" htmlFor="righe">
            Righe
          </label>
          <select
            id="righe"
            className="form-select righe"
            value={righe}
            onChange={(e) => setRighe(Number(e.target.value))}
          >
            {RIGHE.map((n) => (
              <option key={n} value={n}>
                {n}
              </option>
            ))}
          </select>
          {anteprima && (
            <small className="text-secondary">
              {formato.format(anteprima.rows.length)} righe mostrate su circa {formato.format(anteprima.estimatedRows)}
              {mascherate > 0 && ` · ${mascherate} colonne con dati personali mascherati`}
            </small>
          )}
        </div>
      </div>

      {erroreCorrente && <p className="errore">{erroreCorrente}</p>}
      {caricamento && !anteprima && <p>Caricamento...</p>}

      {anteprima && (
        <div className={`card tabella-grezza${caricamento ? ' in-aggiornamento' : ''}`}>
          <div className="table-responsive">
            <table className="table table-sm table-vcenter card-table">
              <thead>
                <tr>
                  <th className="numero-riga">#</th>
                  {anteprima.columns.map((c) => (
                    <th key={c.name} title={c.masked ? 'Dati personali mascherati per il tuo ruolo' : undefined}>
                      <div className="nome-colonna">
                        {c.masked && <IconLock size={14} className="me-1" />}
                        {c.name}
                      </div>
                      <div className="tipo-colonna">{c.type}</div>
                      <Qualita vuoti={c.emptyPercent} />
                    </th>
                  ))}
                </tr>
              </thead>
              <tbody>
                {anteprima.rows.map((riga, i) => (
                  <tr key={i}>
                    <td className="numero-riga">{i + 1}</td>
                    {riga.map((valore, j) => (
                      <td key={j} className={valore === null ? 'nullo' : undefined}>
                        {valore ?? 'null'}
                      </td>
                    ))}
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {anteprima.rows.length === 0 && <p className="p-3 mb-0 text-secondary">La tabella è vuota.</p>}
        </div>
      )}
    </section>
  )
}

// Barra della qualità colonna: verde i valori presenti, grigio i vuoti, come in Power Query
function Qualita({ vuoti }: { vuoti: number | null }) {
  if (vuoti === null) return null
  const pieni = 100 - vuoti
  return (
    <div className="qualita" title={`${pieni.toFixed(1).replace('.', ',')}% valori presenti`}>
      <div className="progress progress-sm">
        <div className="progress-bar bg-success" style={{ width: `${pieni}%` }} />
      </div>
      <span>{vuoti > 0 ? `${vuoti.toFixed(1).replace('.', ',')}% vuoti` : 'nessun vuoto'}</span>
    </div>
  )
}
