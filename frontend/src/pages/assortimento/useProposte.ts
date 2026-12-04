import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { useSearchParams } from 'react-router'
import { DEMO } from '../../api/client'
import {
  getCategories,
  getStores,
  type CategoryResponse,
  type FiltroProposte,
  type ReportProposte,
  type StoreResponse,
} from '../../api/retail'
import { useUtente } from '../../api/utente'
import { caricaProposte } from './cacheProposte'
import { leggiScelte, salvaScelte, type Scelte } from './scelte'

// Caricamento condiviso dalle pagine Assortimento e Saldi (fasi 12-quinquies e 12-sexies). I filtri stanno
// nell'indirizzo (?data=...&negozio=...&categoria=...&vista=...): passando da una pagina all'altra restano gli stessi, e
// l'indirizzo si può copiare. Se l'indirizzo non indica né negozio né merceologia, si ripristinano le ultime scelte
// dell'utente (solo se esistono ancora nell'elenco: un negozio non più visibile viene scartato). La risposta passa dalla
// cache in memoria di cacheProposte. Ogni risposta ricorda la richiesta a cui appartiene: "in caricamento" si ricava dal
// confronto e una risposta arrivata in ritardo non sovrascrive quella giusta (stesso schema della pagina Dati grezzi).

type Cambio = Record<string, string | undefined>

export function useProposte({ conVista = false }: { conVista?: boolean } = {}) {
  const [parametri, setParametri] = useSearchParams()
  const utente = useUtente()
  const data = parametri.get('data') ?? ''
  const negozio = parametri.get('negozio') ?? ''
  const categoria = parametri.get('categoria') ?? ''
  const vista = parametri.get('vista') ?? ''
  const filtro = useMemo<FiltroProposte>(() => ({ data, negozio, categoria }), [data, negozio, categoria])
  const richiesta = `${data}|${negozio}|${categoria}`

  const [negozi, setNegozi] = useState<StoreResponse[]>([])
  const [categorie, setCategorie] = useState<CategoryResponse[]>([])
  const [anagrafiche, setAnagrafiche] = useState<'attesa' | 'pronte' | 'errore'>('attesa')
  const [risultato, setRisultato] = useState<{ richiesta: string; dati: ReportProposte; calcolatoAlle: number } | null>(
    null,
  )
  const [erroreRichiesta, setErroreRichiesta] = useState<{ richiesta: string; messaggio: string } | null>(null)
  const [erroreAnagrafiche, setErroreAnagrafiche] = useState<string | null>(null)
  const [aggiornamenti, setAggiornamenti] = useState(0)
  const forzaProssima = useRef(false)

  const modifica = useCallback(
    (cambio: Cambio) => {
      setParametri(
        (precedenti) => {
          const prossimo = new URLSearchParams(precedenti)
          for (const [chiave, valore] of Object.entries(cambio)) {
            if (valore) prossimo.set(chiave, valore)
            else prossimo.delete(chiave)
          }
          return prossimo
        },
        { replace: true },
      )
    },
    [setParametri],
  )

  const ricorda = (parziale: Scelte) => {
    if (utente?.authenticated) salvaScelte(utente.username, parziale)
  }

  const aggiorna = (cambio: Partial<FiltroProposte>) => {
    modifica(cambio)
    const daSalvare: Scelte = {}
    if (cambio.negozio !== undefined) daSalvare.negozio = cambio.negozio
    if (cambio.categoria !== undefined) daSalvare.categoria = cambio.categoria
    if (Object.keys(daSalvare).length > 0) ricorda(daSalvare)
  }

  // sezione della pagina (solo Saldi): stringa vuota = quella predefinita
  const scegliVista = (valore: string) => {
    modifica({ vista: valore })
    ricorda({ vista: valore })
  }

  useEffect(() => {
    if (DEMO) return
    Promise.all([getStores(), getCategories()])
      .then(([n, c]) => {
        setNegozi(n.filter((s) => s.active))
        setCategorie(c)
        setAnagrafiche('pronte')
      })
      .catch((e: Error) => {
        setErroreAnagrafiche(e.message)
        setAnagrafiche('errore')
      })
  }, [])

  // Ultime scelte da ripristinare nell'indirizzo, se l'indirizzo non indica né negozio né merceologia. Si ricava a ogni
  // passaggio: appena l'indirizzo le contiene (o l'utente cambia un filtro) non c'è più nulla da ripristinare.
  const daRipristinare = useMemo<Cambio>(() => {
    const cambio: Cambio = {}
    if (DEMO || !utente?.authenticated || anagrafiche !== 'pronte') return cambio
    const salvate = leggiScelte(utente.username)
    if (!negozio && !categoria) {
      if (salvate.negozio && negozi.some((s) => s.code === salvate.negozio)) cambio.negozio = salvate.negozio
      if (salvate.categoria && categorie.some((c) => c.name === salvate.categoria)) cambio.categoria = salvate.categoria
    }
    if (conVista && !vista && salvate.vista) cambio.vista = salvate.vista
    return cambio
  }, [utente, anagrafiche, negozi, categorie, negozio, categoria, vista, conVista])

  useEffect(() => {
    if (Object.keys(daRipristinare).length > 0) modifica(daRipristinare)
  }, [daRipristinare, modifica])

  // La richiesta parte quando si conoscono utente ed elenchi e non c'è più nulla da ripristinare: così non si calcola
  // due volte (prima senza filtri, poi con quelli ripristinati)
  const pronto = utente !== null && anagrafiche !== 'attesa' && Object.keys(daRipristinare).length === 0

  useEffect(() => {
    if (DEMO || !pronto) return
    let annullato = false
    const forza = forzaProssima.current
    forzaProssima.current = false
    caricaProposte(filtro, forza)
      .then((voce) => {
        if (!annullato) setRisultato({ richiesta, dati: voce.dati, calcolatoAlle: voce.calcolatoAlle })
      })
      .catch((e: Error) => {
        if (!annullato) setErroreRichiesta({ richiesta, messaggio: e.message })
      })
    return () => {
      annullato = true
    }
  }, [filtro, richiesta, pronto, aggiornamenti])

  // Pulsante Aggiorna: salta la cache e ricalcola
  const ricarica = () => {
    forzaProssima.current = true
    setRisultato(null)
    setErroreRichiesta(null)
    setAggiornamenti((n) => n + 1)
  }

  // I collegamenti tra le due pagine portano i filtri ma non la sezione, che appartiene alla pagina Saldi
  const ricerca = useMemo(() => {
    const senzaVista = new URLSearchParams(parametri)
    senzaVista.delete('vista')
    return senzaVista.toString()
  }, [parametri])

  const report = risultato?.dati ?? null
  const errore = erroreRichiesta?.richiesta === richiesta ? erroreRichiesta.messaggio : erroreAnagrafiche
  const caricamento = risultato?.richiesta !== richiesta && !errore

  return {
    filtro,
    aggiorna,
    negozi,
    categorie,
    report,
    errore,
    caricamento,
    ricerca,
    vista,
    scegliVista,
    calcolatoAlle: risultato?.calcolatoAlle ?? null,
    ricarica,
  }
}
