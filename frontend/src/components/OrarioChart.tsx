import { Bar, CartesianGrid, ComposedChart, Legend, Line, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { HourlyKpi } from '../api/retail'
import { formatNumero, formatPercent2 } from '../utils/format'
import { COLORI } from '../tema'

/** Scontrini per ora (barre) e conversione in negozio (linea, asse destro). */
export default function OrarioChart({ ore, conConversione }: { ore: HourlyKpi[]; conConversione: boolean }) {
  // solo le ore con attività: le ore notturne del negozio fisico restano fuori dal grafico
  const dati = ore
    .filter((o) => o.transactions > 0 || o.visitors > 0)
    // senza ingressi la conversione non esiste: null interrompe la linea invece di farla scendere a zero
    .map((o) => ({
      ...o,
      ora: `${String(o.hour).padStart(2, '0')}:00`,
      conversionRatePct: o.visitors > 0 ? o.conversionRatePct : null,
    }))
  if (dati.length === 0) return <p>Nessuno scontrino nel periodo.</p>

  return (
    <div className="grafico">
      <ResponsiveContainer width="100%" height={300}>
        <ComposedChart data={dati} margin={{ top: 10, right: 16, bottom: 0, left: 0 }}>
          <CartesianGrid strokeDasharray="3 3" vertical={false} />
          <XAxis dataKey="ora" />
          <YAxis yAxisId="scontrini" tickFormatter={(v: number) => formatNumero(v)} />
          {conConversione && <YAxis yAxisId="cr" orientation="right" unit=" %" />}
          <Tooltip
            formatter={(valore, nome) =>
              nome === 'Conversione negozio' ? formatPercent2(Number(valore)) : formatNumero(Number(valore))
            }
          />
          <Legend />
          <Bar yAxisId="scontrini" dataKey="transactions" name="Scontrini" fill={COLORI.primario} />
          {conConversione && (
            <Line
              yAxisId="cr"
              dataKey="conversionRatePct"
              name="Conversione negozio"
              stroke={COLORI.scuro}
              strokeWidth={2}
              dot={false}
            />
          )}
        </ComposedChart>
      </ResponsiveContainer>
    </div>
  )
}
