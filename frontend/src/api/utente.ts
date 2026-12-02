import { useEffect, useState } from 'react'
import { DEMO } from './client'
import { getMe, type MeResponse } from './retail'

// Ruoli dell'applicazione (fase 7). Il server decide sempre; qui servono solo a mostrare o nascondere menu e pagine.
export type Ruolo = 'ADMIN' | 'MANAGER' | 'CASSA'

export const RUOLI_KPI: Ruolo[] = ['MANAGER', 'ADMIN']
export const RUOLI_ANAGRAFICA: Ruolo[] = ['ADMIN']
export const RUOLI_CASSA: Ruolo[] = ['CASSA', 'MANAGER', 'ADMIN']
// Fase 11: le domande all'assistente sono chiamate a pagamento, riservate al manager
export const RUOLI_ASSISTENTE: Ruolo[] = ['MANAGER']
// Fase 11-ter: dati grezzi; il manager riceve dal server i dati personali mascherati
export const RUOLI_DATI_GREZZI: Ruolo[] = ['MANAGER', 'ADMIN']

const ANONIMO: MeResponse = { authenticated: false, username: '', roles: [] }
// Nella demo statica non c'è un server: si vede tutto in sola lettura
const UTENTE_DEMO: MeResponse = { authenticated: true, username: 'demo', roles: ['ADMIN'] }

// Una sola richiesta a /me per caricamento della pagina, condivisa da tutti i componenti
let richiesta: Promise<MeResponse> | null = null

function caricaUtente(): Promise<MeResponse> {
  if (DEMO) return Promise.resolve(UTENTE_DEMO)
  richiesta ??= getMe().catch(() => ANONIMO)
  return richiesta
}

export function haRuolo(utente: MeResponse | null, ruoli: Ruolo[]): boolean {
  return !!utente?.authenticated && utente.roles.some((r) => (ruoli as string[]).includes(r))
}

// Utente collegato: null finché la risposta non arriva
export function useUtente(): MeResponse | null {
  const [utente, setUtente] = useState<MeResponse | null>(null)
  useEffect(() => {
    let attivo = true
    caricaUtente().then((u) => {
      if (attivo) setUtente(u)
    })
    return () => {
      attivo = false
    }
  }, [])
  return utente
}

// Logout: POST /logout con il token CSRF, poi la pagina di login con il messaggio di uscita
export async function esci(): Promise<void> {
  const riga = document.cookie.split('; ').find((c) => c.startsWith('XSRF-TOKEN='))
  const token = riga ? decodeURIComponent(riga.slice('XSRF-TOKEN='.length)) : ''
  await fetch('/logout', { method: 'POST', headers: { 'X-XSRF-TOKEN': token } }).catch(() => undefined)
  window.location.assign('/login?logout')
}
