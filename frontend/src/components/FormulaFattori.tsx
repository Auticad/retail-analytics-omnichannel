import type { ChannelKpi } from '../api/retail'
import { formatDecimale, formatEuro, formatNumero, formatPercent2 } from '../utils/format'

// Un fattore della formula: valore grande, nome sotto
function Fattore({ valore, nome }: { valore: string; nome: string }) {
  return (
    <span className="fattore">
      <strong>{valore}</strong>
      <small>{nome}</small>
    </span>
  )
}

/**
 * Scompone il fatturato di un canale nei suoi fattori:
 *   Visitatori × Conversione × Scontrino medio = Fatturato
 *   UPT × Prezzo medio unitario = Scontrino medio
 * Se il fatturato cambia, la formula mostra quale leva si è mossa.
 */
export default function FormulaFattori({ kpi }: { kpi: ChannelKpi }) {
  const visitatori = kpi.channel === 'ONLINE' ? 'Sessioni' : 'Ingressi'
  return (
    <div className="formula">
      <h3>{kpi.label}</h3>
      <div className="formula-riga">
        <Fattore valore={formatNumero(kpi.visitors)} nome={visitatori} />
        <span className="operatore">×</span>
        <Fattore valore={formatPercent2(kpi.conversionRatePct)} nome="Conversione" />
        <span className="operatore">×</span>
        <Fattore valore={formatEuro(kpi.averageTicket, true)} nome="Scontrino medio" />
        <span className="operatore">=</span>
        <Fattore valore={formatEuro(kpi.revenue)} nome="Fatturato" />
      </div>
      <div className="formula-riga secondaria">
        <Fattore valore={formatDecimale(kpi.unitsPerTransaction)} nome="Pezzi per scontrino (UPT)" />
        <span className="operatore">×</span>
        <Fattore valore={formatEuro(kpi.averageUnitPrice, true)} nome="Prezzo medio unitario" />
        <span className="operatore">=</span>
        <Fattore valore={formatEuro(kpi.averageTicket, true)} nome="Scontrino medio" />
      </div>
    </div>
  )
}
