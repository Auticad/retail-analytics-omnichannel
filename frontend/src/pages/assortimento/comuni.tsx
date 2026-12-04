import type {
  CategoryResponse,
  FaseStagione,
  FiltroProposte,
  PropostaAssortimento,
  ReportProposte,
  StoreResponse,
} from '../../api/retail'
import { DURATA_CACHE_MS } from './cacheProposte'
import { dataBreve, decimale, euro, intero } from './formati'

// Parti comuni alle pagine Assortimento e Saldi (fase 12-quinquies): formattazione, fasi di stagione, calendario,
// barra dei filtri e tabella delle proposte. Le regole stanno sul server; qui si legge e si mostra.

const FASI: Record<FaseStagione, { etichetta: string; classe: string }> = {
  IN_STAGIONE: { etichetta: 'Stagione piena', classe: 'bg-green-lt' },
  PRE_SALDI: { etichetta: 'Pre-saldi', classe: 'bg-yellow-lt' },
  SALDI: { etichetta: 'Saldi', classe: 'bg-red-lt' },
  OUTLET: { etichetta: 'Outlet', classe: 'bg-secondary-lt' },
}

export function BadgeFase({ fase }: { fase: FaseStagione }) {
  return <span className={`badge ${FASI[fase].classe}`}>{FASI[fase].etichetta}</span>
}

// Giorni tra due date ISO (yyyy-MM-dd), in UTC per non risentire dell'ora legale
function giorniTra(da: string, a: string) {
  return Math.round((Date.parse(a) - Date.parse(da)) / 86_400_000)
}

// Barra dei filtri. La categoria è la merceologia: restringe gli elenchi (riassortimenti, sconti, confronto con
// l'outlet) ma non il margine di stagione e l'outlet, che si misurano sull'intera stagione del negozio.
export function FiltriProposte({
  filtro,
  aggiorna,
  negozi,
  categorie,
}: {
  filtro: FiltroProposte
  aggiorna: (cambio: Partial<FiltroProposte>) => void
  negozi: StoreResponse[]
  categorie: CategoryResponse[]
}) {
  return (
    <div className="card mb-3">
      <div className="card-body filtro">
        <label>
          Data di valutazione
          <input
            type="date"
            className="form-control"
            value={filtro.data}
            onChange={(e) => aggiorna({ data: e.target.value })}
          />
        </label>
        <label>
          Negozio
          <select className="form-select" value={filtro.negozio} onChange={(e) => aggiorna({ negozio: e.target.value })}>
            <option value="">Tutti</option>
            {negozi.map((s) => (
              <option key={s.id} value={s.code}>
                {s.code} · {s.name}
              </option>
            ))}
          </select>
        </label>
        <label>
          Merceologia (categoria)
          <select
            className="form-select"
            value={filtro.categoria}
            onChange={(e) => aggiorna({ categoria: e.target.value })}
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
      <div className="card-footer text-secondary small">
        Negozio e merceologia (e la sezione, nella pagina Saldi) vengono ricordati per il tuo utente su questo browser.
        La data no: riparte da oggi.
      </div>
    </div>
  )
}

// Ora del calcolo e pulsante per ricalcolare: la risposta resta valida pochi minuti nella scheda del browser
export function StatoDati({ calcolatoAlle, onAggiorna }: { calcolatoAlle: number | null; onAggiorna: () => void }) {
  if (calcolatoAlle === null) return null
  const ora = new Date(calcolatoAlle).toLocaleTimeString('it-IT', { hour: '2-digit', minute: '2-digit' })
  return (
    <p className="text-secondary small d-flex flex-wrap align-items-center gap-2">
      <span>
        Dati calcolati alle {ora}; restano validi {DURATA_CACHE_MS / 60_000} minuti nel browser.
      </span>
      <button type="button" className="btn btn-sm btn-outline-secondary" onClick={onAggiorna}>
        Aggiorna
      </button>
    </p>
  )
}

// Selettore di sezione di una pagina lunga: un solo pulsante attivo, la scelta sta nell'indirizzo
export function SchedeSezioni<T extends string>({
  schede,
  attiva,
  onScegli,
}: {
  schede: { id: T; titolo: string }[]
  attiva: T
  onScegli: (id: T) => void
}) {
  return (
    <nav aria-label="Sezioni della pagina" className="d-flex flex-wrap gap-2 mb-3">
      {schede.map((s) => (
        <button
          key={s.id}
          type="button"
          className={`btn ${s.id === attiva ? 'btn-primary' : 'btn-outline-primary'}`}
          aria-pressed={s.id === attiva}
          onClick={() => onScegli(s.id)}
        >
          {s.titolo}
        </button>
      ))}
    </nav>
  )
}

// Data di valutazione e rilevazione, con l'avviso quando la data è nel futuro rispetto all'ultima rilevazione
export function PeriodoReport({ report }: { report: ReportProposte }) {
  return (
    <>
      <p className="periodo">
        Valutazione al {dataBreve(report.dataValutazione)} · giacenza rilevata il {dataBreve(report.rilevazione)}
      </p>
      {report.rilevazione && giorniTra(report.rilevazione, report.dataValutazione) > 6 && (
        <p className="nota-grafico">
          Simulazione: la data di valutazione è successiva all'ultima rilevazione. Le regole sono quelle della fase che la
          data indica, ma vendite e giacenze sono quelle del {dataBreve(report.rilevazione)}.
        </p>
      )}
    </>
  )
}

export function TabellaCalendario({ report }: { report: ReportProposte }) {
  return (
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
  )
}

export function TabellaProposte({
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
