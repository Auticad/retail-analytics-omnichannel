import { useEffect, useState } from 'react'
import { DEMO } from '../api/client'
import KpiCard from '../components/KpiCard'
import {
  getCategories,
  getProposteAssortimento,
  getStores,
  type AnalisiOutlet,
  type BilancioStagione,
  type CategoryResponse,
  type ConfrontoLiquidazione,
  type FiltroProposte,
  type FaseStagione,
  type PropostaAssortimento,
  type ReportProposte,
  type StoreResponse,
} from '../api/retail'

// Fasi 12-bis, 12-ter e 12-quater: assortimento, riassortimento, saldi, margine di stagione e outlet. La pagina
// mostra proposte da valutare: nessun ordine e nessuno sconto viene applicato dal sistema. Le regole stanno sul server
// (RegoleAssortimento, RegoleSaldi, CalendarioStagioni, MargineStagione e RegoleOutlet), qui si legge e si mostra.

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

// Margine percentuale con un decimale; nullo quando non c'è un costo su cui calcolarlo
function percento(valore: number | null) {
  return valore === null ? 'n.d.' : `${decimale.format(valore)}%`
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
              titolo="Sconti ridotti per il margine"
              valore={intero.format(report.riepilogo.scontiRidottiPerMargineStagione)}
              nota={`margine medio di stagione sotto il ${report.saldi.margineStagioneMinimo}%`}
            />
            <KpiCard
              titolo="Liquidazione o outlet"
              valore={intero.format(report.riepilogo.confrontiLiquidazione)}
              nota="articoli fermi da confrontare: 70% in ultima settimana o outlet"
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

          {report.bilanci.length > 0 && <BloccoMargineStagione bilanci={report.bilanci} soglia={report.saldi.margineStagioneMinimo} />}

          {report.outlet.length > 0 && <BloccoOutlet righe={report.outlet} soglia={report.saldi.margineStagioneMinimo} />}

          {report.liquidazioni.length > 0 && (
            <BloccoConfronto
              righe={report.liquidazioni}
              totale={report.riepilogo.confrontiLiquidazione}
              liquidazione={report.saldi.scontoUltimaSettimana}
              outlet={report.saldi.scontoOutlet}
            />
          )}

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
                nel primo mese, poi margine medio di stagione per negozio almeno {report.saldi.margineStagioneMinimo}%.
                Outlet: sconto medio {report.saldi.scontoOutlet}% sul listino. Sono ipotesi di lavoro, non dati dei
                fornitori né decreti regionali.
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

function BloccoMargineStagione({ bilanci, soglia }: { bilanci: BilancioStagione[]; soglia: number }) {
  return (
    <>
      <h2 className="h3 mt-4">Margine medio di stagione per negozio</h2>
      <p className="text-secondary small mb-2">
        Vendite già realizzate dall&apos;inizio della stagione più il residuo in giacenza ai prezzi proposti (listino dove
        non c&apos;è una proposta), in percentuale sul costo. Ipotesi ottimistica: tutto il residuo si vende a quel prezzo.
        Dopo il primo mese di saldi gli sconti si riducono per tenere il margine almeno al {soglia}%.
      </p>
      <div className="card">
        <div className="table-responsive">
          <table className="table table-sm table-vcenter card-table">
            <thead>
              <tr>
                <th>Negozio</th>
                <th>Stagione</th>
                <th>Fase</th>
                <th className="text-end">Fatturato realizzato</th>
                <th className="text-end">Margine realizzato</th>
                <th className="text-end">Pezzi in giacenza</th>
                <th className="text-end">Capitale residuo</th>
                <th className="text-end">Ricavo atteso residuo</th>
                <th className="text-end">Margine di stagione</th>
                <th className="text-end">Margine di manovra</th>
                <th className="text-end">Sconti ridotti</th>
                <th className="text-end">Perdita liquidazioni</th>
              </tr>
            </thead>
            <tbody>
              {bilanci.map((b) => (
                <tr key={`${b.negozio}|${b.annata}`}>
                  <td>{b.negozio}</td>
                  <td>{b.annata}</td>
                  <td>
                    <BadgeFase fase={b.fase} />
                  </td>
                  <td className="text-end">{euro.format(b.fatturatoRealizzato)}</td>
                  <td className="text-end">{percento(b.margineRealizzato)}</td>
                  <td className="text-end">{intero.format(b.pezziInGiacenza)}</td>
                  <td className="text-end">{euro.format(b.capitaleResiduo)}</td>
                  <td className="text-end">{euro.format(b.ricavoAttesoResiduo)}</td>
                  <td className="text-end">
                    <span className={b.sottoSoglia ? 'text-danger fw-bold' : ''}>{percento(b.margineStagione)}</span>
                    {b.sottoSoglia && <div className="small text-danger">sotto la soglia</div>}
                  </td>
                  <td className="text-end">{euro.format(b.margineDiManovra)}</td>
                  <td className="text-end">{intero.format(b.scontiRidotti)}</td>
                  <td className="text-end">{euro.format(b.perditaLiquidazioni)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </>
  )
}

function BloccoOutlet({ righe, soglia }: { righe: AnalisiOutlet[]; soglia: number }) {
  return (
    <>
      <h2 className="h3 mt-4">Residuo e outlet</h2>
      <p className="text-secondary small mb-2">
        In pre-saldi e in saldi il residuo è una proiezione: giacenza della rilevazione meno le vendite delle ultime 8
        settimane portate al ritmo di allora fino all&apos;ultimo giorno di saldi, senza l&apos;effetto degli sconti. In
        outlet è la giacenza reale. Il ricavo suppone che tutto il residuo si venda allo sconto medio: è un tetto, non una
        previsione. Soglia del margine di stagione: {soglia}%.
      </p>
      <div className="card">
        <div className="table-responsive">
          <table className="table table-sm table-vcenter card-table">
            <thead>
              <tr>
                <th>Negozio</th>
                <th>Stagione</th>
                <th>Base</th>
                <th className="text-end">Pezzi residuo</th>
                <th className="text-end">% dello stock</th>
                <th className="text-end">Articoli</th>
                <th className="text-end">Capitale al costo</th>
                <th className="text-end">Ricavo atteso</th>
                <th className="text-end">Utile / perdita</th>
                <th className="text-end">Margine senza outlet</th>
                <th className="text-end">Margine con outlet</th>
                <th className="text-end">Impatto (punti)</th>
              </tr>
            </thead>
            <tbody>
              {righe.map((o) => (
                <tr key={`${o.negozio}|${o.annata}`}>
                  <td>{o.negozio}</td>
                  <td>
                    {o.annata}
                    <div className="mt-1">
                      <BadgeFase fase={o.fase} />
                    </div>
                  </td>
                  <td>{o.base === 'PROIEZIONE' ? 'Proiezione' : 'Giacenza reale'}</td>
                  <td className="text-end">
                    {intero.format(o.pezziResiduo)}
                    <div className="text-secondary small">su {intero.format(o.pezziStagione)}</div>
                  </td>
                  <td className="text-end">{percento(o.quotaResiduoPercento)}</td>
                  <td className="text-end">{intero.format(o.articoliInResiduo)}</td>
                  <td className="text-end">{euro.format(o.capitaleAlCosto)}</td>
                  <td className="text-end">
                    {euro.format(o.ricavoAtteso)}
                    <div className="text-secondary small">sconto {o.scontoOutletPercento}%</div>
                  </td>
                  <td className="text-end">
                    <span className={o.utilePerditaVsCosto < 0 ? 'text-danger' : ''}>
                      {euro.format(o.utilePerditaVsCosto)}
                    </span>
                  </td>
                  <td className="text-end">{percento(o.margineSenzaOutlet)}</td>
                  <td className="text-end">
                    <span className={o.margineConOutletSottoSoglia ? 'text-danger fw-bold' : ''}>
                      {percento(o.margineConOutlet)}
                    </span>
                    {o.margineConOutletSottoSoglia && <div className="small text-danger">sotto la soglia</div>}
                  </td>
                  <td className="text-end">
                    {o.impattoMarginePunti === null ? 'n.d.' : decimale.format(o.impattoMarginePunti)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </>
  )
}

function BloccoConfronto({
  righe,
  totale,
  liquidazione,
  outlet,
}: {
  righe: ConfrontoLiquidazione[]
  totale: number
  liquidazione: number
  outlet: number
}) {
  return (
    <>
      <h2 className="h3 mt-4">Liquidazione al {liquidazione}% o outlet al {outlet}%</h2>
      <p className="text-secondary small mb-2">
        Articoli lenti e fermi (nessuna vendita da 2 settimane) nella fascia di listino concordata. Per ciascuno: ricavo se
        tutti i pezzi si vendono a prezzo di liquidazione nell&apos;ultima settimana, ricavo se tutti si vendono in outlet,
        e la quota di pezzi che l&apos;outlet deve vendere per rendere quanto la liquidazione. La decisione è tua: non sono
        modellati tempo, costi di magazzino, costo del capitale e cannibalizzazione dei prezzi.
      </p>
      <div className="card">
        <div className="table-responsive">
          <table className="table table-sm table-vcenter card-table">
            <thead>
              <tr>
                <th>Negozio</th>
                <th>Articolo</th>
                <th className="text-end">Pezzi</th>
                <th className="text-end">Prezzo liquidazione</th>
                <th className="text-end">Prezzo outlet</th>
                <th className="text-end">Ricavo liquidazione</th>
                <th className="text-end">Ricavo outlet</th>
                <th className="text-end">Outlet meno liquidazione</th>
                <th className="text-end">Margine liquidazione</th>
                <th className="text-end">Margine outlet</th>
                <th className="text-end">Pareggio outlet</th>
              </tr>
            </thead>
            <tbody>
              {righe.map((c) => (
                <tr key={`${c.negozio}|${c.sku}`}>
                  <td>{c.negozio}</td>
                  <td>
                    {c.articolo}
                    <div className="text-secondary small">{c.sku}</div>
                  </td>
                  <td className="text-end">{intero.format(c.pezzi)}</td>
                  <td className="text-end">{euro.format(c.prezzoLiquidazione)}</td>
                  <td className="text-end">{euro.format(c.prezzoOutlet)}</td>
                  <td className="text-end">{euro.format(c.ricavoLiquidazione)}</td>
                  <td className="text-end">{euro.format(c.ricavoOutlet)}</td>
                  <td className="text-end">{euro.format(c.differenzaOutletMenoLiquidazione)}</td>
                  <td className="text-end">{percento(c.margineLiquidazionePercento)}</td>
                  <td className="text-end">{percento(c.margineOutletPercento)}</td>
                  <td className="text-end">{c.quotaOutletDiPareggio === null ? 'n.d.' : `${decimale.format(c.quotaOutletDiPareggio)}% dei pezzi`}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {totale > righe.length && (
          <div className="card-footer text-secondary small">
            Mostrate le prime {intero.format(righe.length)} righe su {intero.format(totale)}.
          </div>
        )}
      </div>
    </>
  )
}
