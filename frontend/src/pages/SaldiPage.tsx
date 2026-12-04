import { Link } from 'react-router'
import { DEMO } from '../api/client'
import KpiCard from '../components/KpiCard'
import { BloccoConfronto, BloccoMargineStagione, BloccoOutlet } from './assortimento/BlocchiSaldi'
import {
  FiltriProposte,
  PeriodoReport,
  SchedeSezioni,
  StatoDati,
  TabellaCalendario,
  TabellaProposte,
} from './assortimento/comuni'
import { euro, intero } from './assortimento/formati'
import { useProposte } from './assortimento/useProposte'

// Fasi 12-ter, 12-quater, 12-quinquies e 12-sexies: saldi, margine di stagione e outlet. La pagina mostra proposte da valutare:
// nessuno sconto viene applicato dal sistema. Le regole stanno sul server (RegoleSaldi, CalendarioStagioni,
// MargineStagione e RegoleOutlet), qui si legge e si mostra. La merceologia restringe gli elenchi; il bilancio di
// stagione e l'outlet restano sull'intera stagione del negozio. Dalla 12-sexies le sezioni si scelgono con le schede
// (?vista=...); "Tutte" le mostra una sotto l'altra come prima.

type Vista = 'sconti' | 'margine' | 'outlet' | 'confronto' | 'tutte'
const VISTE: Vista[] = ['sconti', 'margine', 'outlet', 'confronto', 'tutte']

export default function SaldiPage() {
  const {
    filtro,
    aggiorna,
    negozi,
    categorie,
    report,
    errore,
    caricamento,
    ricerca,
    vista,
    scegliVista,
    calcolatoAlle,
    ricarica,
  } = useProposte({ conVista: true })

  if (DEMO) {
    return (
      <section>
        <h1>Saldi e outlet</h1>
        <p>Nella demo statica non c'è un database: la pagina funziona solo con il progetto completo.</p>
      </section>
    )
  }

  // Le schede senza contenuto non compaiono; una sezione sconosciuta o vuota ripiega su "Sconti"
  const schede: { id: Vista; titolo: string }[] = report
    ? [
        { id: 'sconti', titolo: `Sconti (${intero.format(report.riepilogo.sconti)})` },
        ...(report.bilanci.length > 0 ? [{ id: 'margine' as const, titolo: 'Margine di stagione' }] : []),
        ...(report.outlet.length > 0 ? [{ id: 'outlet' as const, titolo: 'Residuo e outlet' }] : []),
        ...(report.liquidazioni.length > 0
          ? [
              {
                id: 'confronto' as const,
                titolo: `Liquidazione o outlet (${intero.format(report.riepilogo.confrontiLiquidazione)})`,
              },
            ]
          : []),
        { id: 'tutte', titolo: 'Tutte' },
      ]
    : []
  const richiesta = VISTE.find((v) => v === vista)
  const attiva: Vista = schede.some((s) => s.id === richiesta) && richiesta ? richiesta : 'sconti'

  return (
    <section className="assortimento">
      <div className="d-flex flex-wrap justify-content-between align-items-start gap-2">
        <h1>Saldi e outlet</h1>
        <Link to={{ pathname: '/assortimento', search: ricerca }} className="btn btn-outline-primary">
          &larr; Assortimento e riassortimento
        </Link>
      </div>
      <p className="nota-grafico">
        Programma di sconti dei saldi, margine di stagione e outlet, calcolati sull'ultima rilevazione di giacenza. Sono
        proposte da valutare: il sistema non applica sconti.
      </p>

      <FiltriProposte filtro={filtro} aggiorna={aggiorna} negozi={negozi} categorie={categorie} />
      <p className="text-secondary small">
        La merceologia restringe l'elenco degli sconti e il confronto con la liquidazione. Il margine di stagione e
        l'outlet restano calcolati sull'intera stagione del negozio, qualunque merceologia scelga.
      </p>

      {errore && <p className="errore">{errore}</p>}
      {caricamento && !report && !errore && <p>Caricamento...</p>}

      {report && (
        <div className={caricamento ? 'in-aggiornamento' : undefined}>
          <PeriodoReport report={report} />
          <StatoDati calcolatoAlle={calcolatoAlle} onAggiorna={ricarica} />
          <TabellaCalendario report={report} />

          <div className="kpi-griglia mb-3">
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
              titolo="Sconti senza margine"
              valore={intero.format(report.riepilogo.scontiSenzaMargine)}
              nota={`margine sul costo sotto il ${report.parametri.margineMinimoPercento}%`}
            />
          </div>

          <SchedeSezioni schede={schede} attiva={attiva} onScegli={(id) => scegliVista(id === 'sconti' ? '' : id)} />

          {(attiva === 'sconti' || attiva === 'tutte') && (
            <>
              <h2 className="h3">Sconti proposti</h2>
              <TabellaProposte righe={report.sconti} tipo="SCONTO" totale={report.riepilogo.sconti} />
            </>
          )}

          {(attiva === 'margine' || attiva === 'tutte') && report.bilanci.length > 0 && (
            <BloccoMargineStagione bilanci={report.bilanci} soglia={report.saldi.margineStagioneMinimo} />
          )}

          {(attiva === 'outlet' || attiva === 'tutte') && report.outlet.length > 0 && (
            <BloccoOutlet righe={report.outlet} soglia={report.saldi.margineStagioneMinimo} />
          )}

          {(attiva === 'confronto' || attiva === 'tutte') && report.liquidazioni.length > 0 && (
            <BloccoConfronto
              righe={report.liquidazioni}
              totale={report.riepilogo.confrontiLiquidazione}
              liquidazione={report.saldi.scontoUltimaSettimana}
              outlet={report.saldi.scontoOutlet}
            />
          )}

          <div className="card mt-4">
            <div className="card-body">
              <div className="subheader mb-2">Ipotesi e definizioni</div>
              <p className="mb-2">{report.definizioni}</p>
              <small className="text-secondary">
                Saldi: promozioni vietate {report.parametri.giorniDivietoPromozioni} giorni prima dei saldi, sconto
                standard {report.parametri.scontoPercento}%. Partenza {report.saldi.scontoIniziale}%, i più fermi (fino al{' '}
                {report.saldi.quotaStockPiuFermi}% dello stock della stagione) {report.saldi.scontoPiuFermi}%, +
                {report.saldi.scalinoLento} punti a settimana (+{report.saldi.scalinoFermo} se fermo da 2 settimane), tetto{' '}
                {report.saldi.tetto}%, ultima settimana {report.saldi.scontoUltimaSettimana}% sui fermi, margine minimo{' '}
                {report.saldi.margineMinimoPrimoMese}% nel primo mese, poi margine medio di stagione per negozio almeno{' '}
                {report.saldi.margineStagioneMinimo}%. Outlet: sconto medio {report.saldi.scontoOutlet}% sul listino. Sono
                ipotesi di lavoro, non decreti regionali.
              </small>
            </div>
          </div>
        </div>
      )}
    </section>
  )
}
