import { useEffect, useState } from 'react'
import { DEMO } from '../api/client'
import KpiCard from '../components/KpiCard'
import {
  getCategories,
  getProposteAssortimento,
  getStores,
  type CategoryResponse,
  type FiltroProposte,
  type FaseStagione,
  type PropostaAssortimento,
  type ReportProposte,
  type StoreResponse,
} from '../api/retail'

// Fasi 12-bis e 12-ter: assortimento, riassortimento e saldi. La pagina mostra proposte da valutare: nessun ordine
// e nessuno sconto viene applicato dal sistema. Le regole stanno sul server (RegoleAssortimento, RegoleSaldi e
// CalendarioStagioni), qui si legge e si mostra.

const intero = new Intl.NumberFormat('it-IT')
const euro = new Intl.NumberFormat('it-IT', { style: 'currency', currency: 'EUR' })
const decimale = new Intl.NumberFormat('it-IT', { minimumFractionDigits: 1, maximumFractionDigits: 1 })

function dataBreve(iso: string | null) {
  if (!iso) return 'n.d.'
  const [a, m, g] = iso.split('-')
  return `${g}/${m}/${a}`
}

const FASI: Record<FaseStagione, { etichetta: string; classe: string }> = {
  IN_STAGIONE: { etichetta: 'Stagione piena', classe: 'bg-green-lt' },
  PRE_SALDI: { etichetta: 'Pre-saldi', classe: 'bg-yellow-lt' },
  SALDI: { etichetta: 'Saldi', classe: 'bg-red-lt' },
  OUTLET: { etichetta: 'Outlet', classe: 'bg-secondary-lt' },
}

function BadgeFase({ fase }: { fase: FaseStagione }) {
  return <span className={`badge ${FASI[fase].classe}`}>{FASI[fase].etichetta}</span>
}

// Giorni tra due date ISO (yyyy-MM-dd), in UTC per non risentire dell'ora legale
function giorniTra(da: string, a: string) {
  return Math.round((Date.parse(a) - Date.parse(da)) / 86_400_000)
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
            Valutazione al {dataBreve(report.dataValutazione)} · giacenza rilevata il {dataBreve(report.rilevazione)}
          </p>
          {report.rilevazione && giorniTra(report.rilevazione, report.dataValutazione) > 6 && (
            <p className="nota-grafico">
              Simulazione: la data di valutazione è successiva all'ultima rilevazione. Le regole sono quelle della fase
              che la data indica, ma vendite e giacenze sono quelle del {dataBreve(report.rilevazione)}.
            </p>
          )}

          <div className="card mb-3">
            <div className="table-responsive">
              <table className="table table-sm table-vcenter card-table">
                <thead>
                  <tr>
                    <th>Stagione</th>
                    <th>Fase</th>
                    <th>Promozioni vietate dal</th>
                    <th>Saldi</th>
                    <th className="text-end">Giorni di prezzo pieno</th>
                  </tr>
                </thead>
                <tbody>
                  {report.calendario.map((c) => (
                    <tr key={c.stagione}>
                      <td>{c.annata}</td>
                      <td>
                        <BadgeFase fase={c.fase} />
                      </td>
                      <td>{dataBreve(c.inizioPreSaldi)}</td>
                      <td>
                        {dataBreve(c.inizioSaldi)} - {dataBreve(c.fineSaldi)}
                      </td>
                      <td className="text-end">
                        {c.giorniAllaFineStagionePiena === null ? '-' : intero.format(c.giorniAllaFineStagionePiena)}
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          </div>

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
              titolo="Sconti programmati"
              valore={intero.format(report.riepilogo.scontiProgrammati)}
              nota="in pre-saldi: partono col primo giorno dei saldi"
            />
            <KpiCard
              titolo="Riordini troppo tardi"
              valore={intero.format(report.riepilogo.riassortimentiTroppoTardi)}
              nota="la merce arriverebbe a prezzo pieno finito"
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
              <h2 className="h3 mt-4">Stagioni in outlet (solo analisi storica)</h2>
              <div className="card">
                <div className="table-responsive">
                  <table className="table table-sm table-vcenter card-table">
                    <thead>
                      <tr>
                        <th>Stagione</th>
                        <th>Fase</th>
                        <th>Outlet dal</th>
                        <th className="text-end">Articoli</th>
                        <th className="text-end">Giacenza</th>
                        <th className="text-end">Venduto 8 sett.</th>
                      </tr>
                    </thead>
                    <tbody>
                      {report.fuoriFinestra.map((s) => (
                        <tr key={s.annata}>
                          <td>{s.annata}</td>
                          <td>
                            <BadgeFase fase={s.fase} />
                          </td>
                          <td>{dataBreve(s.dal)}</td>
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
                {report.parametri.slowMoverCoperturaSettimane} settimane, sconto standard {report.parametri.scontoPercento}%,
                promozioni vietate {report.parametri.giorniDivietoPromozioni} giorni prima dei saldi. Saldi: partenza{' '}
                {report.saldi.scontoIniziale}%, i più fermi (fino al {report.saldi.quotaStockPiuFermi}% dello stock della
                stagione) {report.saldi.scontoPiuFermi}%, +{report.saldi.scalinoLento} punti a settimana (+
                {report.saldi.scalinoFermo} se fermo da 2 settimane), tetto {report.saldi.tetto}%, ultima settimana{' '}
                {report.saldi.scontoUltimaSettimana}% sui fermi, margine minimo {report.saldi.margineMinimoPrimoMese}%
                nel primo mese. Sono ipotesi di lavoro, non dati dei fornitori né decreti regionali.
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
                  <th>Fase</th>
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
                    <td>
                      <BadgeFase fase={r.fase} />
                      {r.applicaDal && <div className="text-secondary small">dal {dataBreve(r.applicaDal)}</div>}
                      {r.fase === 'SALDI' && r.settimanaSaldi !== null && (
                        <div className="text-secondary small">settimana {r.settimanaSaldi}</div>
                      )}
                    </td>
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
