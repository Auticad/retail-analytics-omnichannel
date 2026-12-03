import { useEffect, useState } from 'react'
import { DEMO } from '../api/client'
import KpiCard from '../components/KpiCard'
import {
  getCategories,
  getProposteAssortimento,
  getStores,
  type CategoryResponse,
  type FiltroProposte,
  type PropostaAssortimento,
  type ReportProposte,
  type StoreResponse,
} from '../api/retail'

// Fase 12-bis: assortimento e riassortimento. La pagina mostra proposte da valutare: nessun ordine e nessuno
// sconto viene applicato dal sistema. Le regole stanno sul server (RegoleAssortimento), qui si legge e si mostra.

const intero = new Intl.NumberFormat('it-IT')
const euro = new Intl.NumberFormat('it-IT', { style: 'currency', currency: 'EUR' })
const decimale = new Intl.NumberFormat('it-IT', { minimumFractionDigits: 1, maximumFractionDigits: 1 })

function dataBreve(iso: string | null) {
  if (!iso) return 'n.d.'
  const [a, m, g] = iso.split('-')
  return `${g}/${m}/${a}`
}

export default function AssortimentoPage() {
  const [negozi, setNegozi] = useState<StoreResponse[]>([])
  const [categorie, setCategorie] = useState<CategoryResponse[]>([])
  const [filtro, setFiltro] = useState<FiltroProposte>({ data: '', negozio: '', categoria: '' })
  // Ogni risposta ricorda la richiesta a cui appartiene: "in caricamento" si ricava dal confronto e una risposta
  // arrivata in ritardo non sovrascrive quella giusta (stesso schema della pagina Dati grezzi)
  const [risultato, setRisultato] = useState<{ richiesta: string; dati: ReportProposte } | null>(null)
  const [erroreRichiesta, setErroreRichiesta] = useState<{ richiesta: string; messaggio: string } | null>(null)
  const [erroreAnagrafiche, setErroreAnagrafiche] = useState<string | null>(null)

  const richiesta = `${filtro.data}|${filtro.negozio}|${filtro.categoria}`

  useEffect(() => {
    if (DEMO) return
    Promise.all([getStores(), getCategories()])
      .then(([n, c]) => {
        setNegozi(n.filter((s) => s.active))
        setCategorie(c)
      })
      .catch((e: Error) => setErroreAnagrafiche(e.message))
  }, [])

  useEffect(() => {
    if (DEMO) return
    let annullato = false
    getProposteAssortimento(filtro)
      .then((dati) => {
        if (!annullato) setRisultato({ richiesta, dati })
      })
      .catch((e: Error) => {
        if (!annullato) setErroreRichiesta({ richiesta, messaggio: e.message })
      })
    return () => {
      annullato = true
    }
  }, [filtro, richiesta])

  if (DEMO) {
    return (
      <section>
        <h1>Assortimento</h1>
        <p>Nella demo statica non c'è un database: la pagina funziona solo con il progetto completo.</p>
      </section>
    )
  }

  const report = risultato?.dati ?? null
  const errore = erroreRichiesta?.richiesta === richiesta ? erroreRichiesta.messaggio : erroreAnagrafiche
  const caricamento = risultato?.richiesta !== richiesta && !errore

  return (
    <section className="assortimento">
      <h1>Assortimento e riassortimento</h1>
      <p className="nota-grafico">
        Proposte da valutare, calcolate sull'ultima rilevazione di giacenza e sulle vendite delle 8 settimane
        precedenti. Il sistema non emette ordini e non applica sconti.
      </p>

      <div className="card mb-3">
        <div className="card-body filtro">
          <label>
            Data di valutazione
            <input
              type="date"
              className="form-control"
              value={filtro.data}
              onChange={(e) => setFiltro({ ...filtro, data: e.target.value })}
            />
          </label>
          <label>
            Negozio
            <select
              className="form-select"
              value={filtro.negozio}
              onChange={(e) => setFiltro({ ...filtro, negozio: e.target.value })}
            >
              <option value="">Tutti</option>
              {negozi.map((s) => (
                <option key={s.id} value={s.code}>
                  {s.code} · {s.name}
                </option>
              ))}
            </select>
          </label>
          <label>
            Categoria
            <select
              className="form-select"
              value={filtro.categoria}
              onChange={(e) => setFiltro({ ...filtro, categoria: e.target.value })}
            >
              <option value="">Tutte</option>
              {categorie.map((c) => (
                <option key={c.id} value={c.name}>
                  {c.name}
                </option>
              ))}
            </select>
          </label>
        </div>
      </div>

      {errore && <p className="errore">{errore}</p>}
      {caricamento && !report && !errore && <p>Caricamento...</p>}

      {report && (
        <div className={caricamento ? 'in-aggiornamento' : undefined}>
          <p className="periodo">
            Valutazione al {dataBreve(report.dataValutazione)} · giacenza rilevata il {dataBreve(report.rilevazione)} ·
            stagioni gestite: {report.stagioniGestite.join(', ')} · giorni alla fine della stagione:{' '}
            {report.giorniAllaFineStagione}
          </p>

          <div className="kpi-griglia mb-3">
            <KpiCard
              titolo="Riassortimenti"
              valore={intero.format(report.riepilogo.riassortimenti)}
              nota={`${intero.format(report.riepilogo.pezziDaOrdinare)} pezzi da ordinare`}
            />
            <KpiCard
              titolo="Sconti proposti"
              valore={intero.format(report.riepilogo.sconti)}
              nota={`${euro.format(report.riepilogo.capitaleInSconto)} di capitale immobilizzato`}
            />
            <KpiCard
              titolo="Riordini troppo tardi"
              valore={intero.format(report.riepilogo.riassortimentiTroppoTardi)}
              nota="la merce arriverebbe a fine stagione"
            />
            <KpiCard
              titolo="Riordini sospesi"
              valore={intero.format(report.riepilogo.riassortimentiSospesi)}
              nota="articolo lento: prima lo sconto"
            />
            <KpiCard
              titolo="Sconti senza margine"
              valore={intero.format(report.riepilogo.scontiSenzaMargine)}
              nota={`margine sul costo sotto il ${report.parametri.margineMinimoPercento}%`}
            />
          </div>

          <h2 className="h3">Riassortimenti proposti</h2>
          <TabellaProposte righe={report.riassortimenti} tipo="RIASSORTIMENTO" totale={report.riepilogo.riassortimenti} />

          <h2 className="h3 mt-4">Sconti proposti</h2>
          <TabellaProposte righe={report.sconti} tipo="SCONTO" totale={report.riepilogo.sconti} />

          {report.fuoriFinestra.length > 0 && (
            <>
              <h2 className="h3 mt-4">Stagioni fuori finestra (solo analisi storica)</h2>
              <div className="card">
                <div className="table-responsive">
                  <table className="table table-sm table-vcenter card-table">
                    <thead>
                      <tr>
                        <th>Stagione</th>
                        <th>Finestra di gestione</th>
                        <th className="text-end">Articoli</th>
                        <th className="text-end">Giacenza</th>
                        <th className="text-end">Venduto 8 sett.</th>
                      </tr>
                    </thead>
                    <tbody>
                      {report.fuoriFinestra.map((s) => (
                        <tr key={s.stagione}>
                          <td>{s.stagione}</td>
                          <td>{s.finestra}</td>
                          <td className="text-end">{intero.format(s.articoli)}</td>
                          <td className="text-end">{intero.format(s.giacenza)}</td>
                          <td className="text-end">{intero.format(s.vendutoUltime8Settimane)}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              </div>
            </>
          )}

          <div className="card mt-4">
            <div className="card-body">
              <div className="subheader mb-2">Ipotesi e definizioni</div>
              <p className="mb-2">{report.definizioni}</p>
              <small className="text-secondary">
                Parametri in uso: lead time {report.parametri.leadTimeSettimane} settimane, copertura obiettivo{' '}
                {report.parametri.coperturaObiettivoSettimane} settimane, articolo lento sotto{' '}
                {report.parametri.slowMoverMaxPezziSettimana} pezzo a settimana con copertura oltre{' '}
                {report.parametri.slowMoverCoperturaSettimane} settimane, sconto a scalini fino al{' '}
                {report.parametri.scontoPercento}%. Sono ipotesi di lavoro, non dati dei fornitori.
              </small>
            </div>
          </div>
        </div>
      )}
    </section>
  )
}

function TabellaProposte({
  righe,
  tipo,
  totale,
}: {
  righe: PropostaAssortimento[]
  tipo: 'RIASSORTIMENTO' | 'SCONTO'
  totale: number
}) {
  if (righe.length === 0) {
    return <p className="text-secondary">Nessuna proposta con i filtri scelti.</p>
  }
  const riassortimento = tipo === 'RIASSORTIMENTO'
  return (
    <div className="card">
      <div className="table-responsive">
        <table className="table table-sm table-vcenter card-table">
          <thead>
            <tr>
              {riassortimento && <th>Priorità</th>}
              <th>Negozio</th>
              <th>Articolo</th>
              {riassortimento && <th>Taglia</th>}
              <th>Stagione</th>
              <th className="text-end">Giacenza</th>
              <th className="text-end">Venduto 8 sett.</th>
              <th className="text-end">Copertura (sett.)</th>
              {riassortimento ? (
                <th className="text-end">Da ordinare</th>
              ) : (
                <>
                  <th className="text-end">Sconto</th>
                  <th className="text-end">Prezzo</th>
                  <th className="text-end">Margine</th>
                  <th className="text-end">Capitale</th>
                </>
              )}
              <th>Motivo</th>
            </tr>
          </thead>
          <tbody>
            {righe.map((r) => (
              <tr key={`${r.negozio}|${r.sku}`}>
                {riassortimento && (
                  <td>
                    <span className={`badge ${r.priorita === 'ALTA' ? 'bg-red-lt' : 'bg-yellow-lt'}`}>
                      {r.priorita ?? '-'}
                    </span>
                  </td>
                )}
                <td>{r.negozio}</td>
                <td>
                  {r.articolo}
                  <div className="text-secondary small">{r.sku}</div>
                </td>
                {riassortimento && (
                  <td>
                    {r.taglia ?? '-'}
                    {r.colore ? ` · ${r.colore}` : ''}
                  </td>
                )}
                <td>{r.stagione}</td>
                <td className="text-end">{intero.format(r.giacenza)}</td>
                <td className="text-end">{intero.format(r.vendutoUltime8Settimane)}</td>
                <td className="text-end">
                  {r.coperturaSettimane === null ? 'n.d.' : decimale.format(r.coperturaSettimane)}
                </td>
                {riassortimento ? (
                  <td className="text-end">{r.quantitaDaOrdinare === null ? '-' : intero.format(r.quantitaDaOrdinare)}</td>
                ) : (
                  <>
                    <td className="text-end">{r.scontoPercento === null ? '-' : `${r.scontoPercento}%`}</td>
                    <td className="text-end">
                      {r.prezzoScontato === null ? '-' : euro.format(r.prezzoScontato)}
                      {r.prezzoListino !== null && (
                        <div className="text-secondary small">listino {euro.format(r.prezzoListino)}</div>
                      )}
                    </td>
                    <td className="text-end">
                      {r.margineDopoScontoPercento === null ? '-' : `${decimale.format(r.margineDopoScontoPercento)}%`}
                    </td>
                    <td className="text-end">
                      {r.capitaleImmobilizzato === null ? '-' : euro.format(r.capitaleImmobilizzato)}
                    </td>
                  </>
                )}
                <td className="small">{r.motivo}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </div>
      {totale > righe.length && (
        <div className="card-footer text-secondary small">
          Mostrate le prime {intero.format(righe.length)} righe su {intero.format(totale)}: restringi i filtri per
          vedere le altre. I totali in alto riguardano tutte le proposte.
        </div>
      )}
    </div>
  )
}
