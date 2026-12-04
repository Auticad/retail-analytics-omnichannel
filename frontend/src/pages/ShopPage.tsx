import { useEffect, useMemo, useState, type FormEvent, type ReactNode } from 'react'
import { ApiError, DEMO } from '../api/client'
import {
  createCheckout,
  getCategories,
  getProvinces,
  getCheckout,
  getStores,
  getVariants,
  searchProducts,
  type CategoryResponse,
  type CheckoutRequest,
  type CheckoutResponse,
  type ProductPage,
  type ProductResponse,
  type ProvinceResponse,
  type StoreResponse,
  type VariantResponse,
} from '../api/retail'
import { dimenticaInAttesa, leggiInAttesa, ricordaInAttesa } from '../api/terminale'
import { iniziaSessione, sessionId, traccia } from '../api/tracking'
import { erroreCampo, ripulisci, validaCliente, type CampoCliente, type DatiCliente } from '../api/validazioneCliente'
import { haRuolo, RUOLI_CASSA, useUtente } from '../api/utente'
import CheckoutSummary from '../components/CheckoutSummary'
import PagamentoPos from '../components/PagamentoPos'
import { formatEuro } from '../utils/format'

type Canale = 'STORE' | 'ONLINE'
type Metodo = 'CASH' | 'CARD' | 'POS'

// Riga del carrello nel browser: il prezzo vuoto significa "listino"
interface RigaCarrello {
  chiave: string
  articolo: ProductResponse
  variante: VariantResponse | null
  quantita: number
  prezzo: number | null
  motivo: string
}

// Patch 7.1: stessi campi di CustomerRequest, controllati da validazioneCliente.ts
type Cliente = DatiCliente

const CLIENTE_VUOTO: Cliente = {
  firstName: '',
  lastName: '',
  email: '',
  addressLine: '',
  postalCode: '',
  city: '',
  province: '',
  privacyConsent: false,
}

// Data e ora locali nel formato del campo datetime-local: 2026-11-22T18:30
function adesso(): string {
  const d = new Date()
  d.setMinutes(d.getMinutes() - d.getTimezoneOffset())
  return d.toISOString().slice(0, 16)
}

function Campo({ etichetta, errore, children }: { etichetta: string; errore?: string; children: ReactNode }) {
  return (
    <label className={errore ? 'campo con-errore' : 'campo'}>
      {etichetta}
      {children}
      {errore && <small>{errore}</small>}
    </label>
  )
}

export default function ShopPage() {
  // ---- intestazione: canale, negozio, cassa, data
  const [canaleScelto, setCanale] = useState<Canale>('STORE')
  // Fase 7: la cassa del negozio fisico è per CASSA, MANAGER e ADMIN; tutti gli altri vedono il negozio online
  const utente = useUtente()
  const puoVendereInNegozio = haRuolo(utente, RUOLI_CASSA)
  const canale: Canale = puoVendereInNegozio ? canaleScelto : 'ONLINE'
  const [negozi, setNegozi] = useState<StoreResponse[]>([])
  const [storeId, setStoreId] = useState('')
  const [cassa, setCassa] = useState('C01')
  const [operatore, setOperatore] = useState('OP01')
  const [dataOra, setDataOra] = useState(adesso)

  // ---- ricerca articoli
  const [categorie, setCategorie] = useState<CategoryResponse[]>([])
  const [testo, setTesto] = useState('')
  const [categoria, setCategoria] = useState('')
  const [pagina, setPagina] = useState(0)
  const [risultati, setRisultati] = useState<ProductPage | null>(null)

  // ---- articolo scelto
  const [scelto, setScelto] = useState<ProductResponse | null>(null)
  const [varianti, setVarianti] = useState<VariantResponse[]>([])
  const [varianteId, setVarianteId] = useState('')
  const [quantita, setQuantita] = useState('1')
  const [prezzo, setPrezzo] = useState('')
  const [motivo, setMotivo] = useState('')

  // ---- carrello, cliente, pagamento
  const [carrello, setCarrello] = useState<RigaCarrello[]>([])
  const [promo, setPromo] = useState('')
  const [cliente, setCliente] = useState<Cliente>(CLIENTE_VUOTO)
  // Patch 7.1: elenco chiuso delle province, dallo stesso file usato dal server
  const [province, setProvince] = useState<ProvinceResponse[]>([])
  const sigle = useMemo(() => new Set(province.map((p) => p.code)), [province])
  const [fedelta, setFedelta] = useState('')
  const [metodoScelto, setMetodo] = useState<Metodo>('CASH')
  const [contanti, setContanti] = useState('')

  // ---- esito
  const [errori, setErrori] = useState<Record<string, string>>({})
  const [errore, setErrore] = useState<string | null>(null)
  const [invio, setInvio] = useState(false)
  const [scontrino, setScontrino] = useState<CheckoutResponse | null>(null)
  // Fase 12: carrello in attesa sul terminale POS. secondi = tempo che resta; null se non si sa (cassa ricaricata)
  const [inAttesa, setInAttesa] = useState<{ checkout: CheckoutResponse; secondi: number | null } | null>(null)

  const online = canale === 'ONLINE'
  // Online si paga solo con carta
  const metodo: Metodo = online ? 'CARD' : metodoScelto
  const negozioFisico = negozi.filter((n) => n.code !== 'WEB01')

  // L'elenco dei negozi serve solo alla cassa ed è riservato al personale: per un cliente non si chiede
  useEffect(() => {
    if (DEMO || !puoVendereInNegozio) return
    getStores()
      .then((dati) => {
        setNegozi(dati)
        const primo = dati.find((n) => n.code !== 'WEB01')
        if (primo) setStoreId(String(primo.id))
      })
      .catch((e: Error) => setErrore(e.message))
  }, [puoVendereInNegozio])

  // Fase 12: se la cassa si ricarica con un pagamento sul terminale in corso, lo stato si rilegge per identificativo
  useEffect(() => {
    if (DEMO || !puoVendereInNegozio) return
    const id = leggiInAttesa()
    if (!id) return
    getCheckout(id)
      .then((dati) => {
        if (dati.status === 'PAID') {
          dimenticaInAttesa()
          setScontrino(dati)
        } else {
          setInAttesa({ checkout: dati, secondi: null })
        }
      })
      .catch(() => dimenticaInAttesa())
  }, [puoVendereInNegozio])

  // L'elenco delle province serve solo al negozio online; se non arriva resta il campo di testo
  useEffect(() => {
    if (DEMO || !online || province.length > 0) return
    getProvinces()
      .then(setProvince)
      .catch(() => setProvince([]))
  }, [online, province.length])

  useEffect(() => {
    if (DEMO) return
    getCategories()
      .then(setCategorie)
      .catch(() => undefined)
  }, [])

  // Online: la sessione del funnel parte all'ingresso nel negozio (sistema esterno: il backend)
  useEffect(() => {
    if (online) {
      iniziaSessione()
      traccia('PAGE_VIEW')
    }
  }, [online])

  // Online si paga solo con carta: il metodo cambia insieme al canale
  function cambiaCanale(nuovo: Canale) {
    setCanale(nuovo)
    if (nuovo === 'ONLINE') setMetodo('CARD')
  }

  // Ricerca: online tutto il catalogo, in negozio solo l'assortimento del negozio scelto
  const negozioRicerca = online ? '' : storeId
  useEffect(() => {
    if (DEMO) return
    let annullato = false
    const timer = setTimeout(() => {
      searchProducts({ q: testo, categoryId: categoria, storeId: negozioRicerca, page: pagina })
        .then((dati) => {
          if (!annullato) setRisultati(dati)
        })
        .catch((e: Error) => {
          if (!annullato) setErrore(e.message)
        })
    }, 300) // attende che l'utente smetta di scrivere
    return () => {
      annullato = true
      clearTimeout(timer)
    }
  }, [testo, categoria, negozioRicerca, pagina])

  function scegli(articolo: ProductResponse) {
    setScelto(articolo)
    setQuantita('1')
    setPrezzo(articolo.listPrice.toFixed(2))
    setMotivo('')
    setVarianti([])
    setVarianteId('')
    if (online) traccia('PRODUCT_CLICK', articolo.id)
    getVariants(articolo.id)
      .then((dati) => {
        setVarianti(dati)
        if (dati.length > 0) setVarianteId(String(dati[0].id))
      })
      .catch((e: Error) => setErrore(e.message))
  }

  function aggiungi() {
    if (!scelto) return
    const q = Number(quantita)
    const p = Number(prezzo.replace(',', '.'))
    if (!Number.isInteger(q) || q <= 0) {
      setErrori({ quantita: 'Quantità non valida' })
      return
    }
    if (!(p > 0)) {
      setErrori({ prezzo: 'Prezzo non valido' })
      return
    }
    const modificato = Math.abs(p - scelto.listPrice) > 0.001
    if (modificato && motivo.trim() === '') {
      setErrori({ motivo: 'Indica il motivo del prezzo modificato' })
      return
    }
    const variante = varianti.find((v) => String(v.id) === varianteId) ?? null
    setCarrello((c) => [
      ...c,
      {
        chiave: `${scelto.id}-${variante?.id ?? 0}-${Date.now()}`,
        articolo: scelto,
        variante,
        quantita: q,
        prezzo: modificato ? p : null,
        motivo: modificato ? motivo.trim() : '',
      },
    ])
    if (online) traccia('ADD_TO_CART', scelto.id)
    setErrori({})
    setScelto(null)
  }

  const totale = useMemo(
    () => carrello.reduce((somma, r) => somma + (r.prezzo ?? r.articolo.listPrice) * r.quantita, 0),
    [carrello],
  )

  function nuovaVendita() {
    setCarrello([])
    setScontrino(null)
    setPromo('')
    setContanti('')
    setFedelta('')
    setCliente(CLIENTE_VUOTO)
    setErrori({})
    setErrore(null)
    setDataOra(adesso())
  }

  // Patch 7.1: controllo del singolo campo quando il cliente esce dal campo
  function controlla(campo: CampoCliente, dati: Cliente = cliente) {
    const chiave = `customer.${campo}`
    const messaggio = erroreCampo(campo, dati, sigle)
    setErrori((e) => {
      const { [chiave]: _vecchio, ...resto } = e
      return messaggio ? { ...resto, [chiave]: messaggio } : resto
    })
  }

  // Aggiorna un campo del cliente. Se il campo è già segnato in errore, o se subito = true (menu a tendina),
  // lo ricontrolla con il nuovo valore: l'errore sparisce appena il dato diventa corretto.
  function scrivi(campo: CampoCliente, valore: string, subito = false) {
    const nuovo = { ...cliente, [campo]: valore }
    setCliente(nuovo)
    if (subito || errori[`customer.${campo}`]) controlla(campo, nuovo)
  }

  async function conferma(evento: FormEvent) {
    evento.preventDefault()
    setErrori({})
    setErrore(null)
    if (carrello.length === 0) {
      setErrore('Il carrello è vuoto')
      return
    }
    if (online) traccia('CHECKOUT_START')

    // Patch 7.1: dati del cliente controllati prima dell'invio, con gli stessi messaggi del server
    if (online) {
      const erroriCliente = validaCliente(cliente, sigle)
      if (Object.keys(erroriCliente).length > 0) {
        setErrori(erroriCliente)
        setErrore('Controlla i dati del cliente evidenziati')
        return
      }
    }

    const richiesta: CheckoutRequest = {
      channel: canale,
      storeId: online ? undefined : Number(storeId),
      registerCode: online ? undefined : cassa,
      operatorCode: online ? undefined : operatore,
      businessDateTime: dataOra ? `${dataOra}:00` : undefined,
      lines: carrello.map((r) => ({
        productId: r.articolo.id,
        variantId: r.variante?.id,
        quantity: r.quantita,
        unitPrice: r.prezzo ?? undefined,
        priceReason: r.motivo || undefined,
      })),
      promoCode: promo.trim() || undefined,
      customer: online ? ripulisci(cliente) : undefined,
      loyaltyCard: !online && fedelta.trim() ? fedelta.trim() : undefined,
      paymentMethod: metodo,
      cashReceived: metodo === 'CASH' && contanti ? Number(contanti.replace(',', '.')) : undefined,
      sessionId: online ? sessionId() : undefined,
    }

    setInvio(true)
    try {
      const risposta = await createCheckout(richiesta)
      if (risposta.status === 'PENDING' && risposta.terminalCode) {
        // Pagamento sul terminale: la richiesta vale 90 secondi, l'esito arriva al backend dal terminale
        ricordaInAttesa(risposta.id)
        setInAttesa({ checkout: risposta, secondi: 90 })
        return
      }
      if (risposta.status === 'PENDING' && risposta.paymentUrl) {
        if (online) traccia('PAYMENT_START')
        window.location.assign(risposta.paymentUrl) // pagina del simulatore di pagamento
        return
      }
      setScontrino(risposta)
    } catch (e) {
      if (e instanceof ApiError && Object.keys(e.fieldErrors).length > 0) {
        setErrori(e.fieldErrors)
      }
      setErrore(e instanceof Error ? e.message : String(e))
    } finally {
      setInvio(false)
    }
  }

  if (DEMO) {
    return (
      <section className="scheda">
        <h1>Cassa e negozio online</h1>
        <p>La demo è in sola lettura: per simulare vendite e pagamenti avvia il progetto completo.</p>
      </section>
    )
  }

  if (inAttesa) {
    return (
      <PagamentoPos
        iniziale={inAttesa.checkout}
        secondiIniziali={inAttesa.secondi}
        onPagato={(pagato) => {
          dimenticaInAttesa()
          setInAttesa(null)
          setScontrino(pagato)
        }}
        onChiudi={() => {
          dimenticaInAttesa()
          setInAttesa(null)
        }}
      />
    )
  }

  if (scontrino) {
    return (
      <section className="scheda">
        <h1>Scontrino {scontrino.transactionNumber}</h1>
        <p className="periodo">
          {scontrino.storeCode} · pagamento{' '}
          {scontrino.paymentMethod === 'CASH'
            ? 'in contanti'
            : scontrino.terminalCode
              ? `con carta sul terminale ${scontrino.terminalCode}`
              : 'con carta'}
        </p>
        <CheckoutSummary checkout={scontrino} />
        <div className="azioni">
          <button type="button" onClick={nuovaVendita}>
            Nuova vendita
          </button>
        </div>
      </section>
    )
  }

  return (
    <form onSubmit={conferma}>
      <h1>{online ? 'Negozio online' : 'Cassa del negozio'}</h1>
      {errore && <p className="errore">{errore}</p>}

      <section className="scheda">
        <h2>1 · Canale e intestazione</h2>
        {puoVendereInNegozio && (
          <div className="filtro">
            <button type="button" className={!online ? 'attiva' : ''} onClick={() => cambiaCanale('STORE')}>
              Negozio
            </button>
            <button type="button" className={online ? 'attiva' : ''} onClick={() => cambiaCanale('ONLINE')}>
              Online (WEB01)
            </button>
          </div>
        )}
        <div className="campi">
          {!online && (
            <>
              <Campo etichetta="Negozio" errore={errori.storeId}>
                <select value={storeId} onChange={(e) => setStoreId(e.target.value)}>
                  {negozioFisico.map((n) => (
                    <option key={n.id} value={n.id}>
                      {n.code} · {n.name}
                    </option>
                  ))}
                </select>
              </Campo>
              <Campo etichetta="Cassa">
                <input value={cassa} onChange={(e) => setCassa(e.target.value)} maxLength={10} />
              </Campo>
              <Campo etichetta="Operatore">
                <input value={operatore} onChange={(e) => setOperatore(e.target.value)} maxLength={20} />
              </Campo>
            </>
          )}
          <Campo etichetta="Data e ora della vendita" errore={errori.businessDateTime}>
            <input type="datetime-local" value={dataOra} onChange={(e) => setDataOra(e.target.value)} />
          </Campo>
        </div>
      </section>

      <section className="scheda">
        <h2>2 · Articoli</h2>
        <div className="filtro">
          <label>
            Cerca per nome, marchio, SKU o EAN
            <input
              value={testo}
              onChange={(e) => {
                setTesto(e.target.value)
                setPagina(0)
              }}
              placeholder="es. scarpa running"
            />
          </label>
          <label>
            Categoria
            <select
              value={categoria}
              onChange={(e) => {
                setCategoria(e.target.value)
                setPagina(0)
              }}
            >
              <option value="">Tutte</option>
              {categorie.map((c) => (
                <option key={c.id} value={c.id}>
                  {c.name}
                </option>
              ))}
            </select>
          </label>
        </div>
        {risultati && (
          <>
            <table>
              <thead>
                <tr>
                  <th>SKU</th>
                  <th>Articolo</th>
                  <th>Categoria</th>
                  <th className="num">Listino</th>
                  <th />
                </tr>
              </thead>
              <tbody>
                {risultati.content.map((a) => (
                  <tr key={a.id}>
                    <td>{a.sku}</td>
                    <td>{a.name}</td>
                    <td>{a.category}</td>
                    <td className="num">{formatEuro(a.listPrice, true)}</td>
                    <td className="azioni-riga">
                      <button type="button" onClick={() => scegli(a)}>
                        Scegli
                      </button>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
            <div className="filtro">
              <button type="button" disabled={pagina === 0} onClick={() => setPagina((p) => p - 1)}>
                Precedenti
              </button>
              <span className="periodo">
                Pagina {risultati.page + 1} di {Math.max(risultati.totalPages, 1)} · {risultati.totalElements} articoli
              </span>
              <button type="button" disabled={pagina + 1 >= risultati.totalPages} onClick={() => setPagina((p) => p + 1)}>
                Successivi
              </button>
            </div>
          </>
        )}

        {scelto && (
          <div className="scheda">
            <h2>{scelto.name}</h2>
            <div className="campi">
              <Campo etichetta="Taglia e colore">
                <select value={varianteId} onChange={(e) => setVarianteId(e.target.value)}>
                  {varianti.map((v) => (
                    <option key={v.id} value={v.id}>
                      {v.size} / {v.color} · EAN {v.ean}
                    </option>
                  ))}
                </select>
              </Campo>
              <Campo etichetta="Quantità" errore={errori.quantita}>
                <input type="number" min={1} value={quantita} onChange={(e) => setQuantita(e.target.value)} />
              </Campo>
              <Campo etichetta={`Prezzo (listino ${formatEuro(scelto.listPrice, true)})`} errore={errori.prezzo}>
                <input type="number" min={0.01} step={0.01} value={prezzo} onChange={(e) => setPrezzo(e.target.value)} />
              </Campo>
              <Campo etichetta="Motivo del prezzo modificato" errore={errori.motivo}>
                <input value={motivo} onChange={(e) => setMotivo(e.target.value)} maxLength={80} placeholder="es. articolo esposto" />
              </Campo>
            </div>
            <div className="azioni">
              <button type="button" onClick={aggiungi}>
                Aggiungi al carrello
              </button>
              <button type="button" onClick={() => setScelto(null)}>
                Annulla
              </button>
            </div>
          </div>
        )}
      </section>

      <section className="scheda">
        <h2>3 · Carrello</h2>
        {carrello.length === 0 ? (
          <p className="periodo">Nessun articolo.</p>
        ) : (
          <table>
            <thead>
              <tr>
                <th>Articolo</th>
                <th>Taglia / colore</th>
                <th className="num">Q.tà</th>
                <th className="num">Prezzo</th>
                <th className="num">Importo</th>
                <th />
              </tr>
            </thead>
            <tbody>
              {carrello.map((r, i) => (
                <tr key={r.chiave}>
                  <td>
                    {r.articolo.name}
                    {r.motivo && <small className="periodo"> · {r.motivo}</small>}
                    {(errori[`lines[${i}].productId`] || errori[`lines[${i}].priceReason`]) && (
                      <small className="sotto">
                        <br />
                        {errori[`lines[${i}].productId`] ?? errori[`lines[${i}].priceReason`]}
                      </small>
                    )}
                  </td>
                  <td>{r.variante ? `${r.variante.size} / ${r.variante.color}` : ''}</td>
                  <td className="num">{r.quantita}</td>
                  <td className="num">{formatEuro(r.prezzo ?? r.articolo.listPrice, true)}</td>
                  <td className="num">{formatEuro((r.prezzo ?? r.articolo.listPrice) * r.quantita, true)}</td>
                  <td className="azioni-riga">
                    <button type="button" onClick={() => setCarrello((c) => c.filter((x) => x.chiave !== r.chiave))}>
                      Togli
                    </button>
                  </td>
                </tr>
              ))}
            </tbody>
            <tfoot>
              <tr>
                <th colSpan={4}>Totale prima del codice promozionale</th>
                <th className="num">{formatEuro(totale, true)}</th>
                <th />
              </tr>
            </tfoot>
          </table>
        )}
        <div className="campi">
          <Campo etichetta="Codice promozionale (es. BENVENUTO10)" errore={errori.promoCode}>
            <input value={promo} onChange={(e) => setPromo(e.target.value)} maxLength={30} />
          </Campo>
        </div>
      </section>

      <section className="scheda">
        <h2>4 · Cliente</h2>
        {online ? (
          <div className="campi">
            <Campo etichetta="Nome" errore={errori['customer.firstName']}>
              <input
                value={cliente.firstName}
                maxLength={60}
                autoComplete="given-name"
                onChange={(e) => scrivi('firstName', e.target.value)}
                onBlur={() => controlla('firstName')}
              />
            </Campo>
            <Campo etichetta="Cognome" errore={errori['customer.lastName']}>
              <input
                value={cliente.lastName}
                maxLength={60}
                autoComplete="family-name"
                onChange={(e) => scrivi('lastName', e.target.value)}
                onBlur={() => controlla('lastName')}
              />
            </Campo>
            <Campo etichetta="Email" errore={errori['customer.email']}>
              <input
                type="email"
                value={cliente.email}
                maxLength={120}
                autoComplete="email"
                placeholder="nome@esempio.it"
                onChange={(e) => scrivi('email', e.target.value)}
                onBlur={() => controlla('email')}
              />
            </Campo>
            <Campo etichetta="Indirizzo e numero civico" errore={errori['customer.addressLine']}>
              <input
                value={cliente.addressLine}
                maxLength={120}
                autoComplete="street-address"
                placeholder="Via Roma 12 (oppure snc)"
                onChange={(e) => scrivi('addressLine', e.target.value)}
                onBlur={() => controlla('addressLine')}
              />
            </Campo>
            <Campo etichetta="CAP" errore={errori['customer.postalCode']}>
              <input
                value={cliente.postalCode}
                inputMode="numeric"
                maxLength={5}
                autoComplete="postal-code"
                placeholder="20900"
                onChange={(e) => scrivi('postalCode', e.target.value.replace(/\D/g, ''))}
                onBlur={() => controlla('postalCode')}
              />
            </Campo>
            <Campo etichetta="Città" errore={errori['customer.city']}>
              <input
                value={cliente.city}
                maxLength={60}
                autoComplete="address-level2"
                onChange={(e) => scrivi('city', e.target.value)}
                onBlur={() => controlla('city')}
              />
            </Campo>
            <Campo etichetta="Provincia" errore={errori['customer.province']}>
              {province.length > 0 ? (
                <select
                  value={cliente.province}
                  onChange={(e) => scrivi('province', e.target.value, true)}
                  onBlur={() => controlla('province')}
                >
                  <option value="">Scegli la provincia…</option>
                  {province.map((p) => (
                    <option key={p.code} value={p.code}>
                      {p.name} ({p.code})
                    </option>
                  ))}
                </select>
              ) : (
                <input
                  value={cliente.province}
                  maxLength={2}
                  onChange={(e) => scrivi('province', e.target.value.toUpperCase())}
                  onBlur={() => controlla('province')}
                />
              )}
            </Campo>
            <label className={errori['customer.privacyConsent'] ? 'campo spunta con-errore' : 'campo spunta'}>
              <input
                type="checkbox"
                checked={cliente.privacyConsent}
                onChange={(e) => setCliente({ ...cliente, privacyConsent: e.target.checked })}
              />
              Accetto l'informativa privacy (simulata)
              {errori['customer.privacyConsent'] && <small>{errori['customer.privacyConsent']}</small>}
            </label>
          </div>
        ) : (
          <div className="campi">
            <Campo etichetta="Carta fedeltà (facoltativa)">
              <input value={fedelta} onChange={(e) => setFedelta(e.target.value)} maxLength={20} placeholder="es. FID000123" />
            </Campo>
          </div>
        )}
        {errori.customer && <p className="errore">{errori.customer}</p>}
      </section>

      <section className="scheda">
        <h2>5 · Pagamento</h2>
        <div className="filtro">
          {!online && (
            <button type="button" className={metodo === 'CASH' ? 'attiva' : ''} onClick={() => setMetodo('CASH')}>
              Contanti
            </button>
          )}
          <button type="button" className={metodo === 'CARD' ? 'attiva' : ''} onClick={() => setMetodo('CARD')}>
            {online ? 'Carta' : 'Carta (simulatore)'}
          </button>
          {!online && (
            <button type="button" className={metodo === 'POS' ? 'attiva' : ''} onClick={() => setMetodo('POS')}>
              Paga con POS
            </button>
          )}
        </div>
        {metodo === 'CASH' ? (
          <div className="campi">
            <Campo etichetta="Importo ricevuto" errore={errori.cashReceived}>
              <input type="number" min={0} step={0.01} value={contanti} onChange={(e) => setContanti(e.target.value)} />
            </Campo>
          </div>
        ) : metodo === 'POS' ? (
          <p className="periodo">
            Alla conferma l'importo va al terminale POS del negozio, dove il cliente inserisce carta e PIN: questa
            pagina non li vede. La richiesta vale 90 secondi; lo scontrino nasce solo se il terminale approva.
          </p>
        ) : (
          <p className="periodo">
            Alla conferma si apre il simulatore di pagamento (porta 8090). Il numero della carta resta lì: il negozio
            riceve solo l'esito.
          </p>
        )}
        {errori.paymentMethod && <p className="errore">{errori.paymentMethod}</p>}
        {/* Terminale spento, occupato o non attivo: l'errore deve vedersi qui, accanto al pulsante premuto */}
        {errore && metodo === 'POS' && (
          <p className="errore" role="alert">
            {errore}
          </p>
        )}
        <div className="azioni">
          <button type="submit" disabled={invio || carrello.length === 0}>
            {invio
              ? 'Invio...'
              : metodo === 'CASH'
                ? 'Conferma ed emetti scontrino'
                : metodo === 'POS'
                  ? 'Invia al terminale'
                  : 'Vai al pagamento'}
          </button>
        </div>
      </section>
    </form>
  )
}
