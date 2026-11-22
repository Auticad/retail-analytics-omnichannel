import { Link } from 'react-router'

export default function NotFoundPage() {
  return (
    <section>
      <h1>Pagina non trovata</h1>
      <p>
        L'indirizzo non corrisponde a nessuna pagina. <Link to="/dashboard">Torna alla dashboard</Link>.
      </p>
    </section>
  )
}
