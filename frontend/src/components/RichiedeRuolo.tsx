import { useEffect, type ReactNode } from 'react'
import { vaiAlLogin } from '../api/client'
import { haRuolo, useUtente, type Ruolo } from '../api/utente'

/**
 * Mostra la pagina solo ai ruoli indicati. Senza accesso porta al login, con il ruolo sbagliato spiega perché.
 * È una cortesia per l'utente: anche senza questo componente le API risponderebbero 401 o 403.
 */
export default function RichiedeRuolo({ ruoli, children }: { ruoli: Ruolo[]; children: ReactNode }) {
  const utente = useUtente()
  const anonimo = utente !== null && !utente.authenticated

  useEffect(() => {
    if (anonimo) vaiAlLogin()
  }, [anonimo])

  if (utente === null || anonimo) return <p>Verifica dell'accesso...</p>
  if (!haRuolo(utente, ruoli)) {
    return (
      <section>
        <h1>Accesso non consentito</h1>
        <p>
          Questa pagina è riservata ai ruoli {ruoli.join(', ')}. Sei collegato come <strong>{utente.username}</strong>{' '}
          ({utente.roles.join(', ') || 'nessun ruolo'}).
        </p>
      </section>
    )
  }
  return <>{children}</>
}
