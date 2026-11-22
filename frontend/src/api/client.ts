import { demoKey, parametriPieni } from './demo'

// Indirizzo base delle API. Con il proxy di Vite basta un percorso relativo.
const BASE_URL: string = import.meta.env.VITE_API_URL ?? '/api/v1'

// Modalità demo (build per GitHub Pages): i dati arrivano da file JSON statici
export const DEMO = import.meta.env.MODE === 'demo'

// Parametri di query accettati: i valori vuoti vengono scartati
export type Parametri = Record<string, string | number | null | undefined>

// Forma della risposta ProblemDetail (RFC 9457) prodotta da ApiExceptionHandler
interface Problem {
  title?: string
  detail?: string
  errors?: Record<string, string>
  field?: string
}

// Errore applicativo costruito dalla risposta ProblemDetail di Spring
export class ApiError extends Error {
  readonly status: number
  readonly title: string | null
  readonly fieldErrors: Record<string, string>

  constructor(status: number, problem: Problem | null) {
    super(problem?.detail ?? messaggioPerStato(status))
    this.name = 'ApiError'
    this.status = status
    this.title = problem?.title ?? null
    // 400: { campo: messaggio }; 409 riferito a un campo (es. codice duplicato)
    this.fieldErrors = { ...(problem?.errors ?? {}) }
    if (problem?.field && problem.detail) {
      this.fieldErrors[problem.field] = problem.detail
    }
  }
}

function messaggioPerStato(status: number): string {
  if (status === 0 || status === 502 || status === 503 || status === 504) {
    return 'Backend non raggiungibile: retail-analytics è avviato sulla porta 8081?'
  }
  return `Errore HTTP ${status}`
}

// Trasforma { from: '2026-01-01', to: '' } in "?from=2026-01-01", scartando i valori vuoti
function queryString(params?: Parametri): string {
  const pieni = parametriPieni(params)
  return pieni.length ? `?${new URLSearchParams(pieni.map(([k, v]) => [k, String(v)]))}` : ''
}

interface Opzioni {
  method?: 'GET' | 'POST' | 'PUT' | 'DELETE'
  body?: unknown
  params?: Parametri
}

// Demo: le letture vengono da public/demo/*.json, le scritture non sono disponibili
async function requestDemo<T>(path: string, method: string, params?: Parametri): Promise<T> {
  if (method !== 'GET') {
    throw new ApiError(405, {
      detail: 'Demo in sola lettura: per creare, modificare o eliminare avvia il progetto completo.',
    })
  }
  const risposta = await fetch(`${import.meta.env.BASE_URL}demo/${demoKey(path, params)}.json`)
  if (!risposta.ok) {
    throw new ApiError(404, { detail: 'Dati non presenti nella demo per questa selezione.' })
  }
  return (await risposta.json()) as T
}

// Il tipo T lo decide chi chiama, a partire dai tipi generati dal contratto OpenAPI
export async function request<T>(path: string, { method = 'GET', body, params }: Opzioni = {}): Promise<T> {
  if (DEMO) return requestDemo<T>(path, method, params)

  const headers: Record<string, string> = { Accept: 'application/json' }
  const opzioni: RequestInit = { method, headers }
  if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    opzioni.body = JSON.stringify(body)
  }

  let risposta: Response
  try {
    risposta = await fetch(`${BASE_URL}${path}${queryString(params)}`, opzioni)
  } catch {
    throw new ApiError(0, null) // rete assente o server spento (senza proxy)
  }

  if (risposta.status === 204) return null as T // DELETE riuscita: nessun corpo

  const tipo = risposta.headers.get('Content-Type') ?? ''
  const dati: unknown = tipo.includes('json') ? await risposta.json() : null

  if (!risposta.ok) throw new ApiError(risposta.status, dati as Problem | null)
  return dati as T
}
