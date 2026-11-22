import { useState, type ChangeEvent, type FormEvent, type ReactNode } from 'react'
import { ApiError } from '../api/client'
import type { DistrictResponse, StoreRequestBozza, StoreResponse } from '../api/retail'

// I campi del form lavorano con stringhe; il booleano resta tale
interface Valori {
  code: string
  name: string
  city: string
  province: string
  districtId: string
  sqm: string
  openedOn: string
  active: boolean
}

const VUOTO: Valori = {
  code: '',
  name: '',
  city: '',
  province: '',
  districtId: '',
  sqm: '',
  openedOn: '',
  active: true,
}

// Dal negozio ricevuto dal server ai valori dei campi
function daNegozio(n: StoreResponse): Valori {
  return {
    code: n.code,
    name: n.name,
    city: n.city,
    province: n.province,
    districtId: String(n.districtId),
    sqm: String(n.sqm),
    openedOn: n.openedOn,
    active: n.active,
  }
}

// ...e prima dell'invio ai tipi attesi da StoreRequest (stringhe vuote -> null)
function aRichiesta(v: Valori): StoreRequestBozza {
  return {
    ...v,
    districtId: v.districtId === '' ? null : Number(v.districtId),
    sqm: v.sqm === '' ? null : Number(v.sqm),
    openedOn: v.openedOn === '' ? null : v.openedOn,
  }
}

function Campo({ etichetta, errore, children }: { etichetta: string; errore?: string; children: ReactNode }) {
  return (
    <label className={errore ? 'campo con-errore' : 'campo'}>
      {etichetta}
      {children}
      {errore && <small>{errore}</small>}
    </label>
  )
}

interface Props {
  iniziale: StoreResponse | null
  distretti: DistrictResponse[]
  onSalva: (dati: StoreRequestBozza) => Promise<void>
  onAnnulla: () => void
}

export default function StoreForm({ iniziale, distretti, onSalva, onAnnulla }: Props) {
  const [valori, setValori] = useState<Valori>(iniziale ? daNegozio(iniziale) : VUOTO)
  const [erroriCampo, setErroriCampo] = useState<Record<string, string>>({})
  const [erroreGenerale, setErroreGenerale] = useState<string | null>(null)
  const [invio, setInvio] = useState(false)

  // Un solo gestore per tutti i campi: usa l'attributo name
  function handleChange(evento: ChangeEvent<HTMLInputElement | HTMLSelectElement>) {
    const { name, value } = evento.target
    const checked = evento.target instanceof HTMLInputElement && evento.target.type === 'checkbox'
    setValori((prev) => ({ ...prev, [name]: checked ? (evento.target as HTMLInputElement).checked : value }))
  }

  async function handleSubmit(evento: FormEvent<HTMLFormElement>) {
    evento.preventDefault()
    setInvio(true)
    setErroriCampo({})
    setErroreGenerale(null)
    try {
      await onSalva(aRichiesta(valori))
      if (!iniziale) setValori(VUOTO)
    } catch (e) {
      if (e instanceof ApiError && Object.keys(e.fieldErrors).length > 0) {
        setErroriCampo(e.fieldErrors) // 400 di validazione o 409 sul codice
      } else {
        setErroreGenerale(e instanceof Error ? e.message : String(e))
      }
    } finally {
      setInvio(false)
    }
  }

  return (
    <form className="scheda" onSubmit={handleSubmit} noValidate>
      <h2>{iniziale ? `Modifica negozio ${iniziale.code}` : 'Nuovo negozio'}</h2>
      {erroreGenerale && <p className="errore">{erroreGenerale}</p>}

      <div className="campi">
        <Campo etichetta="Codice" errore={erroriCampo.code}>
          <input name="code" value={valori.code} onChange={handleChange} maxLength={10} />
        </Campo>
        <Campo etichetta="Nome" errore={erroriCampo.name}>
          <input name="name" value={valori.name} onChange={handleChange} />
        </Campo>
        <Campo etichetta="Città" errore={erroriCampo.city}>
          <input name="city" value={valori.city} onChange={handleChange} />
        </Campo>
        <Campo etichetta="Provincia" errore={erroriCampo.province}>
          <input name="province" value={valori.province} onChange={handleChange} />
        </Campo>
        <Campo etichetta="Distretto" errore={erroriCampo.districtId}>
          <select name="districtId" value={valori.districtId} onChange={handleChange}>
            <option value="">Seleziona...</option>
            {distretti.map((d) => (
              <option key={d.id} value={d.id}>
                {d.name}
              </option>
            ))}
          </select>
        </Campo>
        <Campo etichetta="Superficie (m²)" errore={erroriCampo.sqm}>
          <input name="sqm" type="number" value={valori.sqm} onChange={handleChange} />
        </Campo>
        <Campo etichetta="Data di apertura" errore={erroriCampo.openedOn}>
          <input name="openedOn" type="date" value={valori.openedOn} onChange={handleChange} />
        </Campo>
        <label className="campo spunta">
          <input name="active" type="checkbox" checked={valori.active} onChange={handleChange} />
          Attivo
        </label>
      </div>

      <div className="azioni">
        <button type="submit" disabled={invio}>
          {invio ? 'Salvataggio...' : iniziale ? 'Salva modifiche' : 'Crea negozio'}
        </button>
        {iniziale && (
          <button type="button" onClick={onAnnulla}>
            Annulla
          </button>
        )}
      </div>
    </form>
  )
}
