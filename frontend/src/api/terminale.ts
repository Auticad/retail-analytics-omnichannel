// Terminale POS (fase 12). La pagina del terminale non è una rotta di questa app: la serve il container
// pos-terminal, così carta e PIN si digitano lì e non passano da qui né dal backend.

const PORTA_TERMINALE = 8091
const CHIAVE_IN_ATTESA = 'retail-pos-in-attesa'

// Indirizzo della pagina del terminale. Per un indirizzo diverso: VITE_POS_TERMINAL_URL nel file .env del frontend.
export function urlTerminale(): string {
  const configurato = import.meta.env.VITE_POS_TERMINAL_URL as string | undefined
  return configurato || `http://${window.location.hostname}:${PORTA_TERMINALE}/`
}

// Il carrello in attesa sul terminale si ricorda per scheda del browser: se la cassa si ricarica, o si esce e si
// rientra, lo stato si rilegge per identificativo. Il backend completa la vendita anche a cassa chiusa; qui si evita
// che l'operatore non lo sappia. Archivio non disponibile o pieno: la cassa funziona, senza questo recupero.
export function ricordaInAttesa(id: string): void {
  try {
    sessionStorage.setItem(CHIAVE_IN_ATTESA, id)
  } catch {
    // niente recupero dopo un ricaricamento
  }
}

export function leggiInAttesa(): string | null {
  try {
    return sessionStorage.getItem(CHIAVE_IN_ATTESA)
  } catch {
    return null
  }
}

export function dimenticaInAttesa(): void {
  try {
    sessionStorage.removeItem(CHIAVE_IN_ATTESA)
  } catch {
    // niente da fare
  }
}
