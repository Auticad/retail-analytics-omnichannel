import { DEMO } from './client'
import { sendEvent, type WebEventRequest } from './retail'

// Identificativo della sessione del negozio online: uno per scheda del browser.
// sessionStorage può non essere disponibile (navigazione privata, iframe): si ripiega sulla memoria.
const CHIAVE = 'retail-shop-session'
let inMemoria: string | null = null

export function sessionId(): string {
  try {
    const salvato = sessionStorage.getItem(CHIAVE)
    if (salvato) return salvato
    const nuovo = crypto.randomUUID()
    sessionStorage.setItem(CHIAVE, nuovo)
    return nuovo
  } catch {
    inMemoria ??= crypto.randomUUID()
    return inMemoria
  }
}

// Gli eventi del funnel sono "fire and forget": un errore di tracciamento non deve bloccare la vendita
export function traccia(type: WebEventRequest['type'], productId?: number): void {
  if (DEMO) return
  sendEvent({ sessionId: sessionId(), type, productId }).catch(() => undefined)
}

// SESSION_START una sola volta per sessione
export function iniziaSessione(): void {
  try {
    if (sessionStorage.getItem(`${CHIAVE}-avviata`)) return
    sessionStorage.setItem(`${CHIAVE}-avviata`, '1')
  } catch {
    // senza sessionStorage si registra a ogni apertura della pagina
  }
  traccia('SESSION_START')
}
