import {
  Bar,
  CartesianGrid,
  ComposedChart,
  Legend,
  Line,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from 'recharts'
import type { MonthlySales } from '../api/retail'
import { formatEuro } from '../utils/format'
import { COLORI } from '../tema'

const inMigliaia = (valore: number) => `${Math.round(valore / 1000)}k`

export default function MonthlyChart({ dati }: { dati: MonthlySales[] }) {
  if (dati.length === 0) return <p>Nessuna vendita nel periodo.</p>

  return (
    <div className="grafico">
      <ResponsiveContainer width="100%" height={320}>
        <ComposedChart data={dati} margin={{ top: 10, right: 16, bottom: 0, left: 0 }}>
          <CartesianGrid strokeDasharray="3 3" vertical={false} />
          <XAxis dataKey="month" />
          <YAxis tickFormatter={inMigliaia} />
          <Tooltip formatter={(valore) => formatEuro(Number(valore))} />
          <Legend />
          <Bar dataKey="revenue" name="Fatturato" fill={COLORI.primario} />
          <Line dataKey="target" name="Obiettivo" stroke={COLORI.scuro} strokeWidth={2} dot={false} />
        </ComposedChart>
      </ResponsiveContainer>
    </div>
  )
}
