import type { AnalisiOutlet, BilancioStagione, ConfrontoLiquidazione } from '../../api/retail'
import { BadgeFase } from './comuni'
import { decimale, euro, intero, percento } from './formati'

// Blocchi della pagina Saldi (fasi 12-ter e 12-quater): margine di stagione, residuo e outlet, confronto con la
// liquidazione. Il bilancio e l'outlet riguardano l'intera stagione del negozio, qualunque sia la categoria scelta.

export function BloccoMargineStagione({ bilanci, soglia }: { bilanci: BilancioStagione[]; soglia: number }) {
  return (
    <>
      <h2 className="h3 mt-4">Margine medio di stagione per negozio</h2>
      <p className="text-secondary small mb-2">
        Vendite già realizzate dall&apos;inizio della stagione più il residuo in giacenza ai prezzi proposti (listino dove
        non c&apos;è una proposta), in percentuale sul costo. Ipotesi ottimistica: tutto il residuo si vende a quel prezzo.
        Dopo il primo mese di saldi gli sconti si riducono per tenere il margine almeno al {soglia}%.
      </p>
      <div className="card">
        <div className="table-responsive">
          <table className="table table-sm table-vcenter card-table">
            <thead>
              <tr>
                <th>Negozio</th>
                <th>Stagione</th>
                <th>Fase</th>
                <th className="text-end">Fatturato realizzato</th>
                <th className="text-end">Margine realizzato</th>
                <th className="text-end">Pezzi in giacenza</th>
                <th className="text-end">Capitale residuo</th>
                <th className="text-end">Ricavo atteso residuo</th>
                <th className="text-end">Margine di stagione</th>
                <th className="text-end">Margine di manovra</th>
                <th className="text-end">Sconti ridotti</th>
                <th className="text-end">Perdita liquidazioni</th>
              </tr>
            </thead>
            <tbody>
              {bilanci.map((b) => (
                <tr key={`${b.negozio}|${b.annata}`}>
                  <td>{b.negozio}</td>
                  <td>{b.annata}</td>
                  <td>
                    <BadgeFase fase={b.fase} />
                  </td>
                  <td className="text-end">{euro.format(b.fatturatoRealizzato)}</td>
                  <td className="text-end">{percento(b.margineRealizzato)}</td>
                  <td className="text-end">{intero.format(b.pezziInGiacenza)}</td>
                  <td className="text-end">{euro.format(b.capitaleResiduo)}</td>
                  <td className="text-end">{euro.format(b.ricavoAttesoResiduo)}</td>
                  <td className="text-end">
                    <span className={b.sottoSoglia ? 'text-danger fw-bold' : ''}>{percento(b.margineStagione)}</span>
                    {b.sottoSoglia && <div className="small text-danger">sotto la soglia</div>}
                  </td>
                  <td className="text-end">{euro.format(b.margineDiManovra)}</td>
                  <td className="text-end">{intero.format(b.scontiRidotti)}</td>
                  <td className="text-end">{euro.format(b.perditaLiquidazioni)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </>
  )
}

export function BloccoOutlet({ righe, soglia }: { righe: AnalisiOutlet[]; soglia: number }) {
  return (
    <>
      <h2 className="h3 mt-4">Residuo e outlet</h2>
      <p className="text-secondary small mb-2">
        In pre-saldi e in saldi il residuo è una proiezione: giacenza della rilevazione meno le vendite delle ultime 8
        settimane portate al ritmo di allora fino all&apos;ultimo giorno di saldi, senza l&apos;effetto degli sconti. In
        outlet è la giacenza reale. Il ricavo suppone che tutto il residuo si venda allo sconto medio: è un tetto, non una
        previsione. Soglia del margine di stagione: {soglia}%.
      </p>
      <div className="card">
        <div className="table-responsive">
          <table className="table table-sm table-vcenter card-table">
            <thead>
              <tr>
                <th>Negozio</th>
                <th>Stagione</th>
                <th>Base</th>
                <th className="text-end">Pezzi residuo</th>
                <th className="text-end">% dello stock</th>
                <th className="text-end">Articoli</th>
                <th className="text-end">Capitale al costo</th>
                <th className="text-end">Ricavo atteso</th>
                <th className="text-end">Utile / perdita</th>
                <th className="text-end">Margine senza outlet</th>
                <th className="text-end">Margine con outlet</th>
                <th className="text-end">Impatto (punti)</th>
              </tr>
            </thead>
            <tbody>
              {righe.map((o) => (
                <tr key={`${o.negozio}|${o.annata}`}>
                  <td>{o.negozio}</td>
                  <td>
                    {o.annata}
                    <div className="mt-1">
                      <BadgeFase fase={o.fase} />
                    </div>
                  </td>
                  <td>{o.base === 'PROIEZIONE' ? 'Proiezione' : 'Giacenza reale'}</td>
                  <td className="text-end">
                    {intero.format(o.pezziResiduo)}
                    <div className="text-secondary small">su {intero.format(o.pezziStagione)}</div>
                  </td>
                  <td className="text-end">{percento(o.quotaResiduoPercento)}</td>
                  <td className="text-end">{intero.format(o.articoliInResiduo)}</td>
                  <td className="text-end">{euro.format(o.capitaleAlCosto)}</td>
                  <td className="text-end">
                    {euro.format(o.ricavoAtteso)}
                    <div className="text-secondary small">sconto {o.scontoOutletPercento}%</div>
                  </td>
                  <td className="text-end">
                    <span className={o.utilePerditaVsCosto < 0 ? 'text-danger' : ''}>
                      {euro.format(o.utilePerditaVsCosto)}
                    </span>
                  </td>
                  <td className="text-end">{percento(o.margineSenzaOutlet)}</td>
                  <td className="text-end">
                    <span className={o.margineConOutletSottoSoglia ? 'text-danger fw-bold' : ''}>
                      {percento(o.margineConOutlet)}
                    </span>
                    {o.margineConOutletSottoSoglia && <div className="small text-danger">sotto la soglia</div>}
                  </td>
                  <td className="text-end">
                    {o.impattoMarginePunti === null ? 'n.d.' : decimale.format(o.impattoMarginePunti)}
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </div>
    </>
  )
}

export function BloccoConfronto({
  righe,
  totale,
  liquidazione,
  outlet,
}: {
  righe: ConfrontoLiquidazione[]
  totale: number
  liquidazione: number
  outlet: number
}) {
  return (
    <>
      <h2 className="h3 mt-4">Liquidazione al {liquidazione}% o outlet al {outlet}%</h2>
      <p className="text-secondary small mb-2">
        Articoli lenti e fermi (nessuna vendita da 2 settimane) nella fascia di listino concordata. Per ciascuno: ricavo se
        tutti i pezzi si vendono a prezzo di liquidazione nell&apos;ultima settimana, ricavo se tutti si vendono in outlet,
        e la quota di pezzi che l&apos;outlet deve vendere per rendere quanto la liquidazione. La decisione è tua: non sono
        modellati tempo, costi di magazzino, costo del capitale e cannibalizzazione dei prezzi.
      </p>
      <div className="card">
        <div className="table-responsive">
          <table className="table table-sm table-vcenter card-table">
            <thead>
              <tr>
                <th>Negozio</th>
                <th>Articolo</th>
                <th className="text-end">Pezzi</th>
                <th className="text-end">Prezzo liquidazione</th>
                <th className="text-end">Prezzo outlet</th>
                <th className="text-end">Ricavo liquidazione</th>
                <th className="text-end">Ricavo outlet</th>
                <th className="text-end">Outlet meno liquidazione</th>
                <th className="text-end">Margine liquidazione</th>
                <th className="text-end">Margine outlet</th>
                <th className="text-end">Pareggio outlet</th>
              </tr>
            </thead>
            <tbody>
              {righe.map((c) => (
                <tr key={`${c.negozio}|${c.sku}`}>
                  <td>{c.negozio}</td>
                  <td>
                    {c.articolo}
                    <div className="text-secondary small">{c.sku}</div>
                  </td>
                  <td className="text-end">{intero.format(c.pezzi)}</td>
                  <td className="text-end">{euro.format(c.prezzoLiquidazione)}</td>
                  <td className="text-end">{euro.format(c.prezzoOutlet)}</td>
                  <td className="text-end">{euro.format(c.ricavoLiquidazione)}</td>
                  <td className="text-end">{euro.format(c.ricavoOutlet)}</td>
                  <td className="text-end">{euro.format(c.differenzaOutletMenoLiquidazione)}</td>
                  <td className="text-end">{percento(c.margineLiquidazionePercento)}</td>
                  <td className="text-end">{percento(c.margineOutletPercento)}</td>
                  <td className="text-end">{c.quotaOutletDiPareggio === null ? 'n.d.' : `${decimale.format(c.quotaOutletDiPareggio)}% dei pezzi`}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {totale > righe.length && (
          <div className="card-footer text-secondary small">
            Mostrate le prime {intero.format(righe.length)} righe su {intero.format(totale)}.
          </div>
        )}
      </div>
    </>
  )
}
