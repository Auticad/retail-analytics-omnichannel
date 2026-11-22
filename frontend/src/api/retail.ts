import { request } from './client'
import type { components } from './schema'

// Tipi generati da openapi/openapi.json (npm run api:types): se un DTO Java cambia,
// il codice che usa il campo modificato non compila più.
type Schemi = components['schemas']
export type DistrictResponse = Schemi['DistrictResponse']
export type StoreResponse = Schemi['StoreResponse']
export type StoreRequest = Schemi['StoreRequest']
export type KpiSummary = Schemi['KpiSummary']
export type MonthlySales = Schemi['MonthlySales']
export type StorePerformance = Schemi['StorePerformance']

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
