import type { CheckoutResponse } from '../api/retail'
import { formatEuro } from '../utils/format'

// Tabella sintetica degli articoli di uno scontrino o di un ordine, con i totali
export default function CheckoutSummary({ checkout }: { checkout: CheckoutResponse }) {
  return (
    <>
      <table>
        <thead>
          <tr>
            <th>Articolo</th>
            <th>Taglia / colore</th>
            <th className="num">Q.tà</th>
            <th className="num">Listino</th>
            <th className="num">Prezzo</th>
            <th className="num">Importo</th>
          </tr>
        </thead>
        <tbody>
          {checkout.lines.map((riga) => (
            <tr key={`${riga.productId}-${riga.variantId}-${riga.unitPrice}`}>
              <td>
                {riga.name}
                <br />
                <small className="periodo">
                  {riga.sku}
                  {riga.priceReason ? ` · ${riga.priceReason}` : ''}
                </small>
              </td>
              <td>{[riga.size, riga.color].filter(Boolean).join(' / ')}</td>
              <td className="num">{riga.quantity}</td>
              <td className="num">{formatEuro(riga.listPrice, true)}</td>
              <td className="num">{formatEuro(riga.unitPrice, true)}</td>
              <td className="num">{formatEuro(riga.amount, true)}</td>
            </tr>
          ))}
        </tbody>
        <tfoot>
          <tr>
            <th colSpan={2}>Totale ({checkout.units} pezzi)</th>
            <th className="num" colSpan={3}>
              {checkout.discountTotal > 0 ? `di cui sconti ${formatEuro(checkout.discountTotal, true)}` : ''}
            </th>
            <th className="num">{formatEuro(checkout.totalAmount, true)}</th>
          </tr>
        </tfoot>
      </table>
      {checkout.paymentMethod === 'CASH' && checkout.change != null && (
        <p className="periodo">
          Contanti ricevuti {formatEuro(checkout.cashReceived, true)} · resto {formatEuro(checkout.change, true)}
        </p>
      )}
    </>
  )
}
