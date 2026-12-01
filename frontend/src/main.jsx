import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
// Restyling: prima il CSS di Tabler (Bootstrap 5 compreso), poi le regole del progetto che lo completano
import '@tabler/core/dist/css/tabler.min.css'
import './index.css'
import App from './App'

// Restyling, parte 2: dopo un nuovo build le pagine hanno file con nomi nuovi (DashboardPage-<impronta>.js).
// Una scheda aperta prima del riavvio chiederebbe i file vecchi e mostrerebbe "Failed to fetch dynamically
// imported module": Vite emette allora l'evento vite:preloadError e qui ricarichiamo la pagina.
// Al massimo una volta ogni 30 secondi, per non entrare in un ciclo se il file manca davvero.
window.addEventListener('vite:preloadError', (evento) => {
  const chiave = 'ricarica-dopo-nuovo-build'
  try {
    const ultima = Number(sessionStorage.getItem(chiave) ?? 0)
    if (Date.now() - ultima < 30_000) return
    sessionStorage.setItem(chiave, String(Date.now()))
  } catch {
    // sessionStorage non disponibile: si ricarica comunque una volta
  }
  evento.preventDefault()
  window.location.reload()
})

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
