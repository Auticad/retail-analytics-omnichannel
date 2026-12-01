import { StrictMode } from 'react'
import { createRoot } from 'react-dom/client'
// Restyling: prima il CSS di Tabler (Bootstrap 5 compreso), poi le regole del progetto che lo completano
import '@tabler/core/dist/css/tabler.min.css'
import './index.css'
import App from './App'

createRoot(document.getElementById('root')).render(
  <StrictMode>
    <App />
  </StrictMode>,
)
