import { Link } from 'react-router'
import { DEMO } from '../api/client'
import KpiCard from '../components/KpiCard'
import {
  BadgeFase,
  FiltriProposte,
  PeriodoReport,
  StatoDati,
  TabellaCalendario,
  TabellaProposte,
} from './assortimento/comuni'
import { dataBreve, intero } from './assortimento/formati'
import { useProposte } from './assortimento/useProposte'

// Fasi 12-bis, 12-quinquies e 12-sexies: assortimento e riassortimento. La pagina mostra proposte da valutare: nessun ordine viene
// emesso dal sistema. Saldi, margine di stagione e outlet stanno nella pagina Saldi. Le regole stanno sul server
// (RegoleAssortimento e CalendarioStagioni), qui si legge e si mostra.

export default function AssortimentoPage() {
  const { filtro, aggiorna, negozi, categorie, report, errore, caricamento, ricerca, calcolatoAlle, ricarica } = useProposte()

  if (DEMO) {
    return (
      <section>
        <h1>Assortimento</h1>
        <p>Nella demo statica non c'è un database: la pagina funziona solo con il progetto completo.</p>
      </section>
    )
  }

  return (
    <section className="assortimento">
      <div className="d-flex flex-wrap justify-content-between align-items-start gap-2">
        <h1>Assortimento e riassortimento</h1>
        <Link to={{ pathname: '/saldi', search: ricerca }} className="btn btn-outline-primary">
          Saldi e outlet &rarr;
        </Link>
      </div>
      <p className="nota-grafico">
        Proposte da valutare, calcolate sull'ultima rilevazione di giacenza e sulle vendite delle 8 settimane
        precedenti. Il sistema non emette ordini. Sconti, margine di stagione e outlet sono nella pagina Saldi.
      </p>

      <FiltriProposte filtro={filtro} aggiorna={aggiorna} negozi={negozi} categorie={categorie} />

      {errore && <p className="errore">{errore}</p>}
      {caricamento && !report && !errore && <p>Caricamento...</p>}

      {report && (
        <div className={caricamento ? 'in-aggiornamento' : undefined}>
          <PeriodoReport report={report} />
          <StatoDati calcolatoAlle={calcolatoAlle} onAggiorna={ricarica} />
          <TabellaCalendario report={report} />

          <div className="kpi-griglia mb-3">
            <KpiCard
              titolo="Riassortimenti"
              valore={intero.format(report.riepilogo.riassortimenti)}
              nota={`${intero.format(report.riepilogo.pezziDaOrdinare)} pezzi da ordinare`}
            />
            <KpiCard
              titolo="Riordini troppo tardi"
              valore={intero.format(report.riepilogo.riassortimentiTroppoTardi)}
              nota="la merce arriverebbe a prezzo pieno finito"
            />
            <KpiCard
              titolo="Riordini sospesi"
              valore={intero.format(report.riepilogo.riassortimentiSospesi)}
              nota="articolo lento: prima lo sconto (pagina Saldi)"
            />
          </div>

          <h2 className="h3">Riassortimenti proposti</h2>
          <TabellaProposte righe={report.riassortimenti} tipo="RIASSORTIMENTO" totale={report.riepilogo.riassortimenti} />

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
                {report.parametri.slowMoverCoperturaSettimane} settimane. Sono ipotesi di lavoro, non dati dei fornitori.
              </small>
            </div>
          </div>
        </div>
      )}
    </section>
  )
}
