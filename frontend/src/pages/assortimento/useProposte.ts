import { useEffect, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router'
import { DEMO } from '../../api/client'
import {
  getCategories,
  getProposteAssortimento,
  getStores,
  type CategoryResponse,
  type FiltroProposte,
  type ReportProposte,
  type StoreResponse,
} from '../../api/retail'

// Caricamento condiviso dalle pagine Assortimento e Saldi (fase 12-quinquies). I filtri stanno nell'indirizzo
// (?data=...&negozio=...&categoria=...): passando da una pagina all'altra restano gli stessi, e l'indirizzo si può
// copiare. Ogni risposta ricorda la richiesta a cui appartiene: "in caricamento" si ricava dal confronto e una risposta
// arrivata in ritardo non sovrascrive quella giusta (stesso schema della pagina Dati grezzi).
export function useProposte() {
  const [parametri, setParametri] = useSearchParams()
  const data = parametri.get('data') ?? ''
  const negozio = parametri.get('negozio') ?? ''
  const categoria = parametri.get('categoria') ?? ''
  const filtro = useMemo<FiltroProposte>(() => ({ data, negozio, categoria }), [data, negozio, categoria])
  const richiesta = `${data}|${negozio}|${categoria}`

  const [negozi, setNegozi] = useState<StoreResponse[]>([])
  const [categorie, setCategorie] = useState<CategoryResponse[]>([])
  const [risultato, setRisultato] = useState<{ richiesta: string; dati: ReportProposte } | null>(null)
  const [erroreRichiesta, setErroreRichiesta] = useState<{ richiesta: string; messaggio: string } | null>(null)
  const [erroreAnagrafiche, setErroreAnagrafiche] = useState<string | null>(null)

  const aggiorna = (cambio: Partial<FiltroProposte>) => {
    const prossimo = new URLSearchParams(parametri)
    for (const [chiave, valore] of Object.entries(cambio)) {
      if (valore) prossimo.set(chiave, valore)
      else prossimo.delete(chiave)
    }
    setParametri(prossimo, { replace: true })
  }

  useEffect(() => {
    if (DEMO) return
    Promise.all([getStores(), getCategories()])
      .then(([n, c]) => {
        setNegozi(n.filter((s) => s.active))
        setCategorie(c)
      })
      .catch((e: Error) => setErroreAnagrafiche(e.message))
  }, [])

  useEffect(() => {
    if (DEMO) return
    let annullato = false
    getProposteAssortimento(filtro)
      .then((dati) => {
        if (!annullato) setRisultato({ richiesta, dati })
      })
      .catch((e: Error) => {
        if (!annullato) setErroreRichiesta({ richiesta, messaggio: e.message })
      })
    return () => {
      annullato = true
    }
  }, [filtro, richiesta])

  const report = risultato?.dati ?? null
  const errore = erroreRichiesta?.richiesta === richiesta ? erroreRichiesta.messaggio : erroreAnagrafiche
  const caricamento = risultato?.richiesta !== richiesta && !errore

  return { filtro, aggiorna, negozi, categorie, report, errore, caricamento, ricerca: parametri.toString() }
}
