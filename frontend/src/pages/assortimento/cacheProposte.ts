import { getProposteAssortimento, type FiltroProposte, type ReportProposte } from '../../api/retail'

// Cache in memoria del rapporto (fase 12-sexies), condivisa dalle pagine Assortimento e Saldi. Il calcolo sul server
// è costoso e la stessa richiesta serve a entrambe le pagine: finché la risposta ha meno di cinque minuti non si
// richiede. Una richiesta già partita viene condivisa, non ripetuta. La cache vive solo nella scheda: un
// ricaricamento o l'uscita dall'applicazione la svuotano, e non finisce nel browser (sono dati commerciali).

export const DURATA_CACHE_MS = 5 * 60 * 1000
const MAX_VOCI = 12

export interface VoceProposte {
  dati: ReportProposte
  calcolatoAlle: number
}

const risposte = new Map<string, VoceProposte>()
const inVolo = new Map<string, Promise<VoceProposte>>()

export function chiaveProposte(f: FiltroProposte): string {
  return `${f.data}|${f.negozio}|${f.categoria}`
}

function dallaCache(chiave: string): VoceProposte | null {
  const voce = risposte.get(chiave)
  if (!voce) return null
  if (Date.now() - voce.calcolatoAlle > DURATA_CACHE_MS) {
    risposte.delete(chiave)
    return null
  }
  return voce
}

// forza = true salta la cache e richiede di nuovo (pulsante Aggiorna)
export function caricaProposte(filtro: FiltroProposte, forza = false): Promise<VoceProposte> {
  const chiave = chiaveProposte(filtro)
  if (!forza) {
    const voce = dallaCache(chiave)
    if (voce) return Promise.resolve(voce)
    const inCorso = inVolo.get(chiave)
    if (inCorso) return inCorso
  }
  const richiesta: Promise<VoceProposte> = getProposteAssortimento(filtro)
    .then((dati) => {
      const voce = { dati, calcolatoAlle: Date.now() }
      risposte.set(chiave, voce)
      // oltre il limite si scarta la voce più vecchia (la Map conserva l'ordine di inserimento)
      for (const vecchia of risposte.keys()) {
        if (risposte.size <= MAX_VOCI) break
        risposte.delete(vecchia)
      }
      return voce
    })
    .finally(() => {
      if (inVolo.get(chiave) === richiesta) inVolo.delete(chiave)
    })
  inVolo.set(chiave, richiesta)
  return richiesta
}
