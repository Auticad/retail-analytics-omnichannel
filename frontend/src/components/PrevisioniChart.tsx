import { CartesianGrid, Legend, Line, LineChart, ReferenceLine, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { COLORI } from '../tema'

export interface PuntoPrevisione {
  data: string
  previsto: number
  // null: giorno senza consuntivo (futuro), la linea si interrompe
  consuntivo: number | null
}

const giornoMese = (iso: string) => `${iso.slice(8, 10)}/${iso.slice(5, 7)}`

/** Previsto (linea tratteggiata) e consuntivo (linea piena); la riga verticale segna l'ultimo giorno completo. */
export default function PrevisioniChart({
  punti,
  ultimoGiorno,
  formato,
}: {
  punti: PuntoPrevisione[]
  ultimoGiorno: string | null
  formato: (valore: number) => string
}) {
  if (punti.length === 0) return <p>Nessuna previsione nel periodo.</p>
  return (
    <div className="grafico">
      <ResponsiveContainer width="100%" height={320}>
        <LineChart data={punti} margin={{ top: 10, right: 16, bottom: 0, left: 16 }}>
          <CartesianGrid strokeDasharray="3 3" vertical={false} />
          <XAxis dataKey="data" tickFormatter={giornoMese} minTickGap={16} />
          <YAxis tickFormatter={(v: number) => formato(v)} width={80} />
          <Tooltip formatter={(valore) => formato(Number(valore))} labelFormatter={(d) => giornoMese(String(d))} />
          <Legend />
          {ultimoGiorno && punti.some((p) => p.data === ultimoGiorno) && (
            <ReferenceLine x={ultimoGiorno} stroke={COLORI.griglia} strokeWidth={2} />
          )}
          <Line dataKey="consuntivo" name="Consuntivo" stroke={COLORI.primario} strokeWidth={2} dot />
          <Line dataKey="previsto" name="Previsto" stroke={COLORI.scuro} strokeWidth={2} strokeDasharray="6 4" dot={false} />
        </LineChart>
      </ResponsiveContainer>
    </div>
  )
}
