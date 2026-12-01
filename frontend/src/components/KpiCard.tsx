interface Props {
  titolo: string
  valore: string
  nota?: string
}

// Restyling con Tabler: scheda (card) con titolo piccolo maiuscolo, valore grande e nota
export default function KpiCard({ titolo, valore, nota }: Props) {
  return (
    <div className="card card-sm kpi">
      <div className="card-body">
        <div className="subheader">{titolo}</div>
        <div className="kpi-valore">{valore}</div>
        {nota && <div className="text-secondary small">{nota}</div>}
      </div>
    </div>
  )
}
