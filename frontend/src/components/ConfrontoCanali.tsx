import type { ChannelKpi, ChannelReport } from '../api/retail'
import { formatDecimale, formatEuro, formatNumero, formatPercent, formatPercent2 } from '../utils/format'

// Una riga per indicatore, una colonna per canale: si confronta leggendo da sinistra a destra
const RIGHE: { nome: string; valore: (k: ChannelKpi) => string }[] = [
  { nome: 'Fatturato', valore: (k) => formatEuro(k.revenue) },
  { nome: 'Quota del fatturato', valore: (k) => formatPercent(k.revenueSharePct) },
  { nome: 'Scontrini / ordini', valore: (k) => formatNumero(k.transactions) },
  { nome: 'Pezzi', valore: (k) => formatNumero(k.units) },
  { nome: 'Ingressi / sessioni', valore: (k) => formatNumero(k.visitors) },
  { nome: 'Conversione', valore: (k) => formatPercent2(k.conversionRatePct) },
  { nome: 'Scontrino medio', valore: (k) => formatEuro(k.averageTicket, true) },
  { nome: 'UPT', valore: (k) => formatDecimale(k.unitsPerTransaction) },
  { nome: 'Prezzo medio unitario', valore: (k) => formatEuro(k.averageUnitPrice, true) },
]

export default function ConfrontoCanali({ report }: { report: ChannelReport }) {
  // con un solo canale il totale coincide con lui: niente colonna doppia
  const colonne = report.channels.length > 1 ? [...report.channels, report.total] : report.channels
  return (
    <table>
      <thead>
        <tr>
          <th>Indicatore</th>
          {colonne.map((k) => (
            <th key={k.channel} className="num">
              {k.label}
            </th>
          ))}
        </tr>
      </thead>
      <tbody>
        {RIGHE.map((riga) => (
          <tr key={riga.nome}>
            <td>{riga.nome}</td>
            {colonne.map((k) => (
              <td key={k.channel} className="num">
                {/* la conversione del totale somma ingressi e sessioni: non è un dato confrontabile */}
                {k.channel === 'ALL' && riga.nome === 'Conversione' ? '–' : riga.valore(k)}
              </td>
            ))}
          </tr>
        ))}
      </tbody>
    </table>
  )
}
