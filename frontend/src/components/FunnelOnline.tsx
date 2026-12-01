import { Bar, BarChart, CartesianGrid, LabelList, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { FunnelReport } from '../api/retail'
import { formatNumero, formatPercent, formatPercent2 } from '../utils/format'
import KpiCard from './KpiCard'
import { COLORI } from '../tema'

export default function FunnelOnline({ funnel }: { funnel: FunnelReport }) {
  if (funnel.steps[0].count === 0) return <p>Nessuna sessione online nel periodo.</p>

  // etichetta a destra della barra: quanti arrivano dal passo precedente
  const dati = funnel.steps.map((s, i) => ({
    ...s,
    etichetta: i === 0 ? formatNumero(s.count) : `${formatNumero(s.count)} · ${formatPercent(s.rateFromPreviousPct)}`,
  }))

  return (
    <>
      <div className="kpi-griglia">
        <KpiCard titolo="Conversione online" valore={formatPercent2(funnel.conversionRatePct)} nota="ordini / sessioni" />
        <KpiCard
          titolo="Abbandono del carrello"
          valore={formatPercent(funnel.cartAbandonmentPct)}
          nota="carrelli che non diventano ordini"
        />
        <KpiCard
          titolo="Pagamenti non riusciti"
          valore={formatPercent(funnel.paymentFailurePct)}
          nota="pagamenti avviati senza ordine"
        />
      </div>
      <div className="grafico">
        <ResponsiveContainer width="100%" height={280}>
          <BarChart data={dati} layout="vertical" margin={{ top: 5, right: 140, bottom: 5, left: 10 }}>
            <CartesianGrid strokeDasharray="3 3" horizontal={false} />
            <XAxis type="number" scale="sqrt" hide />
            <YAxis type="category" dataKey="label" width={150} />
            <Tooltip formatter={(valore) => formatNumero(Number(valore))} />
            <Bar dataKey="count" name="Quantità" fill={COLORI.primario}>
              <LabelList dataKey="etichetta" position="right" />
            </Bar>
          </BarChart>
        </ResponsiveContainer>
        <p className="nota-grafico">
          Barre in scala a radice quadrata: le sessioni sono circa 50 volte gli ordini e in scala lineare gli ultimi
          passi non si vedrebbero.
        </p>
      </div>
    </>
  )
}
