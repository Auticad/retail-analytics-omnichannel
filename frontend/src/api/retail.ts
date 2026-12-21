import { request } from './client'
import type { components, operations } from './schema'

// Tipi generati da openapi/openapi.json (npm run api:types): se un DTO Java cambia,
// il codice che usa il campo modificato non compila più.
type Schemi = components['schemas']
export type DistrictResponse = Schemi['DistrictResponse']
export type StoreResponse = Schemi['StoreResponse']
export type StoreRequest = Schemi['StoreRequest']
export type KpiSummary = Schemi['KpiSummary']
export type MonthlySales = Schemi['MonthlySales']
export type StorePerformance = Schemi['StorePerformance']
// Fase 3 e 4: catalogo, cassa e negozio online
export type ProductResponse = Schemi['ProductResponse']
export type ProductPage = Schemi['PageResponseProductResponse']
export type VariantResponse = Schemi['VariantResponse']
export type CategoryResponse = Schemi['CategoryResponse']
export type CheckoutRequest = Schemi['CheckoutRequest']
export type CheckoutResponse = Schemi['CheckoutResponse']
export type CheckoutLineResponse = Schemi['CheckoutLineResponse']
export type WebEventRequest = Schemi['WebEventRequest']
// Patch 7.1: elenco chiuso delle province per l'indirizzo del cliente
export type ProvinceResponse = Schemi['ProvinceResponse']
// Fase 7: utente collegato e ruoli
export type MeResponse = Schemi['MeResponse']
// Fase 5: KPI omnicanale
export type ChannelReport = Schemi['ChannelReport']
export type ChannelKpi = Schemi['ChannelKpi']
export type FunnelReport = Schemi['FunnelReport']
export type FunnelStep = Schemi['FunnelStep']
export type HourlyKpi = Schemi['HourlyKpi']
// Fase 11: assistente KPI
export type AskResponse = Schemi['AskResponse']
// Nel contratto mode è facoltativo (il server usa KPI se manca): qui serve il tipo senza undefined
export type AssistantMode = NonNullable<Schemi['AskRequest']['mode']>
export type DailySummaryResponse = Schemi['DailySummaryResponse']

// Valori accettati dal parametro channel, letti dal contratto ("STORE" | "ONLINE"); '' = tutti i canali
type CanaleApi = NonNullable<NonNullable<operations['channel']['parameters']['query']>['channel']>
export type Canale = CanaleApi | ''

// Il form può inviare campi vuoti come null: è il server, con @NotNull, a rispondere
// con il messaggio di validazione sotto il campo giusto.
export type StoreRequestBozza = { [K in keyof StoreRequest]-?: StoreRequest[K] | null }

// Periodo di analisi in formato yyyy-MM-dd; vuoti = ultimi 12 mesi con dati
export interface Periodo {
  from: string
  to: string
}

// Anagrafiche
export const getDistricts = () => request<DistrictResponse[]>('/districts')
export const getCategories = () => request<CategoryResponse[]>('/categories')

// Catalogo: ricerca paginata per testo (nome, marchio, SKU, EAN), categoria e negozio
export interface RicercaArticoli {
  q: string
  categoryId: string
  storeId: string
  page: number
}
export const searchProducts = (r: RicercaArticoli) =>
  request<ProductPage>('/products', { params: { ...r, size: 10 } })
export const getVariants = (productId: number) => request<VariantResponse[]>(`/products/${productId}/variants`)

// Cassa e negozio online
export const createCheckout = (body: CheckoutRequest) =>
  request<CheckoutResponse>('/shop/checkouts', { method: 'POST', body })
export const getCheckout = (id: string) => request<CheckoutResponse>(`/shop/checkouts/${id}`)
export const getProvinces = () => request<ProvinceResponse[]>('/shop/provinces')
export const sendEvent = (event: WebEventRequest) => request<null>('/events', { method: 'POST', body: event })

// Negozi: CRUD
export const getStores = (districtId?: string) =>
  request<StoreResponse[]>('/stores', { params: { districtId } })
export const createStore = (store: StoreRequestBozza) =>
  request<StoreResponse>('/stores', { method: 'POST', body: store })
export const updateStore = (id: number, store: StoreRequestBozza) =>
  request<StoreResponse>(`/stores/${id}`, { method: 'PUT', body: store })
export const deleteStore = (id: number) => request<null>(`/stores/${id}`, { method: 'DELETE' })

// KPI
export const getKpiSummary = (periodo: Periodo) =>
  request<KpiSummary>('/kpi/summary', { params: { ...periodo } })
export const getKpiMonthly = (periodo: Periodo) =>
  request<MonthlySales[]>('/kpi/monthly', { params: { ...periodo } })
export const getKpiStores = (periodo: Periodo) =>
  request<StorePerformance[]>('/kpi/stores', { params: { ...periodo } })

// KPI omnicanale (fase 5): il parametro channel vuoto viene scartato da request()
export const getKpiChannel = (periodo: Periodo, canale: Canale) =>
  request<ChannelReport>('/kpi/channel', { params: { ...periodo, channel: canale } })
export const getKpiFunnel = (periodo: Periodo) => request<FunnelReport>('/kpi/funnel', { params: { ...periodo } })
export const getKpiHourly = (periodo: Periodo, canale: Canale) =>
  request<HourlyKpi[]>('/kpi/hourly', { params: { ...periodo, channel: canale } })

// Assistente KPI (fase 11): domanda in linguaggio naturale (solo MANAGER) e commento di un giorno (default ieri).
// Dal 1/12 la domanda ha una modalità: KPI (risposte brevi sui dati) o ESTESO (consulente di retail analytics).
// Fase 15: WEB è la chat di prova con fonti esterne; consent=true solo se la persona accetta il proprio nome nel registro d'uso.
export const askAssistant = (question: string, mode: AssistantMode = 'KPI', consent?: boolean) =>
  request<AskResponse>('/assistant/ask', {
    method: 'POST',
    body: consent === undefined ? { question, mode } : { question, mode, consent },
  })
export const getDailySummary = (date?: string) =>
  request<DailySummaryResponse>('/assistant/daily-summary', { params: { date } })

// Dati grezzi (fase 11-ter): tabelle dell'applicazione e dello schema thelook, prime righe come testo.
// Tipi scritti qui e non presi dal contratto: così il build non dipende dalla rigenerazione di schema.d.ts.
// Corrispondono ai record RawTable, RawColumn e RawPreview del back-end.
export interface RawTable {
  schema: string
  name: string
  estimatedRows: number
}
export interface RawColumn {
  name: string
  type: string
  emptyPercent: number | null
  masked: boolean
}
export interface RawPreview {
  schema: string
  table: string
  estimatedRows: number
  limit: number
  columns: RawColumn[]
  rows: (string | null)[][]
}
export const getRawTables = () => request<RawTable[]>('/raw/tables')
export const getRawPreview = (schema: string, tabella: string, righe: number) =>
  request<RawPreview>(`/raw/tables/${encodeURIComponent(schema)}/${encodeURIComponent(tabella)}`, {
    params: { limit: righe },
  })

// Assortimento, riassortimento e saldi (fasi 12-bis, 12-ter e 12-quater): proposte da valutare, mai ordini o sconti
// applicati. Tipi scritti qui, come per i dati grezzi: corrispondono ai record PropostaAssortimento, ReportProposte,
// RiepilogoProposte, StagioneFuoriFinestra, StagioneCalendario, ParametriAssortimento, ParametriSaldi,
// BilancioStagione, AnalisiOutlet e ConfrontoLiquidazione del back-end.
export type AzioneAssortimento = 'RIASSORTIMENTO' | 'SCONTO'
export type FaseStagione = 'IN_STAGIONE' | 'PRE_SALDI' | 'SALDI' | 'OUTLET'
export interface PropostaAssortimento {
  azione: AzioneAssortimento
  priorita: 'ALTA' | 'MEDIA' | null
  negozio: string
  sku: string
  articolo: string
  categoria: string
  stagione: string
  taglia: string | null
  colore: string | null
  giacenza: number
  vendutoUltime8Settimane: number
  vendutoSettimanale: number
  coperturaSettimane: number | null
  quantitaDaOrdinare: number | null
  scontoPercento: number | null
  prezzoListino: number | null
  prezzoScontato: number | null
  margineDopoScontoPercento: number | null
  capitaleImmobilizzato: number | null
  motivo: string
  fase: FaseStagione
  // in pre-saldi: il primo giorno dei saldi, da cui lo sconto si può applicare
  applicaDal: string | null
  settimanaSaldi: number | null
}
export interface RiepilogoProposte {
  riassortimenti: number
  pezziDaOrdinare: number
  sconti: number
  capitaleInSconto: number
  riassortimentiTroppoTardi: number
  riassortimentiSospesi: number
  scontiSenzaMargine: number
  scontiProgrammati: number
  scontiRidottiPerMargineStagione: number
  confrontiLiquidazione: number
}
export interface StagioneFuoriFinestra {
  stagione: string
  annata: string
  fase: FaseStagione
  dal: string
  articoli: number
  giacenza: number
  vendutoUltime8Settimane: number
}
export interface ParametriAssortimento {
  leadTimeSettimane: number
  coperturaObiettivoSettimane: number
  slowMoverMaxPezziSettimana: number
  slowMoverCoperturaSettimane: number
  margineMinimoPercento: number
  scontoPercento: number
  giorniDivietoPromozioni: number
}
export interface ParametriSaldi {
  scontoIniziale: number
  scontoPiuFermi: number
  quotaStockPiuFermi: number
  scalinoLento: number
  scalinoFermo: number
  tetto: number
  scontoUltimaSettimana: number
  margineMinimoPrimoMese: number
  // nullo: nessun pavimento sul singolo articolo dopo il primo mese, vale il margine di stagione
  margineMinimoDopoPrimoMese: number | null
  primoMeseGiorni: number
  fasciaListinoMin: number | null
  fasciaListinoMax: number | null
  scontoOutlet: number
  margineStagioneMinimo: number
}
// Margine medio di una stagione in un negozio: vendite realizzate più residuo ai prezzi proposti (ipotesi ottimistica)
export interface BilancioStagione {
  negozio: string
  stagione: string
  annata: string
  fase: FaseStagione
  fatturatoRealizzato: number
  costoRealizzato: number
  margineRealizzato: number | null
  pezziInGiacenza: number
  capitaleResiduo: number
  ricavoAttesoResiduo: number
  margineStagione: number | null
  margineDiManovra: number
  sottoSoglia: boolean
  scontiRidotti: number
  perditaLiquidazioni: number
}
// Il residuo che va all'outlet allo sconto medio: proiezione in pre-saldi e saldi, giacenza reale in outlet
export interface AnalisiOutlet {
  negozio: string
  stagione: string
  annata: string
  fase: FaseStagione
  base: 'PROIEZIONE' | 'RESIDUO_REALE'
  scontoOutletPercento: number
  pezziStagione: number
  pezziResiduo: number
  quotaResiduoPercento: number
  articoliInResiduo: number
  capitaleAlCosto: number
  ricavoAtteso: number
  utilePerditaVsCosto: number
  margineSenzaOutlet: number | null
  margineConOutlet: number | null
  impattoMarginePunti: number | null
  margineConOutletSottoSoglia: boolean
}
// Articolo lento e fermo: liquidazione dell'ultima settimana contro outlet
export interface ConfrontoLiquidazione {
  negozio: string
  sku: string
  articolo: string
  categoria: string
  stagione: string
  pezzi: number
  prezzoListino: number
  prezzoLiquidazione: number
  prezzoOutlet: number
  ricavoLiquidazione: number
  ricavoOutlet: number
  differenzaOutletMenoLiquidazione: number
  margineLiquidazionePercento: number | null
  margineOutletPercento: number | null
  quotaOutletDiPareggio: number | null
}
export interface StagioneCalendario {
  stagione: string
  annata: string
  fase: FaseStagione
  inizioPreSaldi: string
  inizioSaldi: string
  fineSaldi: string
  giorniAllaFineStagionePiena: number | null
}
export interface ReportProposte {
  dataValutazione: string
  rilevazione: string | null
  negozio: string | null
  categoria: string | null
  calendario: StagioneCalendario[]
  parametri: ParametriAssortimento
  saldi: ParametriSaldi
  riepilogo: RiepilogoProposte
  riassortimenti: PropostaAssortimento[]
  sconti: PropostaAssortimento[]
  fuoriFinestra: StagioneFuoriFinestra[]
  bilanci: BilancioStagione[]
  outlet: AnalisiOutlet[]
  liquidazioni: ConfrontoLiquidazione[]
  definizioni: string
}
export interface FiltroProposte {
  data: string
  negozio: string
  categoria: string
}
export const getProposteAssortimento = (f: FiltroProposte) =>
  request<ReportProposte>('/assortimento/proposte', { params: { ...f } })

// Previsioni (fase 13). Il contratto non dice quali campi possono essere null: lo si precisa qui.
type Annullabili<T, K extends keyof T> = Omit<T, K> & { [P in K]: T[P] | null }
export type ForecastRun = Annullabili<Schemi['ForecastRunResponse'], 'weatherUntil' | 'note'>
export type ForecastRow = Annullabili<
  Schemi['ForecastRow'],
  'modelValue' | 'modelVariant' | 'weatherSource' | 'actual' | 'deviation' | 'deviationPercent'
>
export interface ForecastReport {
  lastRun: ForecastRun | null
  from: string
  to: string
  attribution: string | null
  rows: ForecastRow[]
}
export type AnomalyReport = Omit<Schemi['AnomalyReport'], 'rows'> & { rows: ForecastRow[] }
export type Misura = 'vendite' | 'ingressi'
export const getForecast = (measure: Misura) => request<ForecastReport>('/kpi/forecast', { params: { measure } })
export const getAnomalies = (measure: Misura, threshold?: number) =>
  request<AnomalyReport>('/kpi/anomalies', { params: { measure, threshold } })
export const calculateForecast = () => request<ForecastRun>('/forecast/runs', { method: 'POST' })

// Utente collegato (fase 7): per un visitatore anonimo authenticated = false
export const getMe = () => request<MeResponse>('/me')
