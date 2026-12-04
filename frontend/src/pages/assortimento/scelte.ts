// Ultime scelte dell'utente (fase 12-sexies): negozio, merceologia e sezione della pagina Saldi. Si salvano nel
// browser, una voce per utente, e solo quando l'utente cambia un filtro: un indirizzo copiato da altri non modifica
// le tue scelte. La data non si salva: riaprendo la pagina si vuole la data di oggi, non quella di una visita vecchia.
// localStorage può non essere disponibile (navigazione privata, iframe): senza, restano gli indirizzi.

export interface Scelte {
  negozio?: string
  categoria?: string
  vista?: string
}

const PREFISSO = 'retail-proposte-scelte:'

function testo(valore: unknown): string | undefined {
  return typeof valore === 'string' && valore.length <= 80 ? valore : undefined
}

export function leggiScelte(utente: string): Scelte {
  try {
    const grezzo = localStorage.getItem(PREFISSO + utente)
    if (!grezzo) return {}
    const oggetto: unknown = JSON.parse(grezzo)
    if (typeof oggetto !== 'object' || oggetto === null) return {}
    const r = oggetto as Record<string, unknown>
    return { negozio: testo(r.negozio), categoria: testo(r.categoria), vista: testo(r.vista) }
  } catch {
    return {}
  }
}

// Aggiorna solo i campi indicati e conserva gli altri
export function salvaScelte(utente: string, parziale: Scelte): void {
  try {
    localStorage.setItem(PREFISSO + utente, JSON.stringify({ ...leggiScelte(utente), ...parziale }))
  } catch {
    // nessun salvataggio: le scelte restano nell'indirizzo
  }
}
