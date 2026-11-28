import type { ComponentType } from 'react'
import { createBrowserRouter, Navigate, NavLink, Outlet, RouterProvider } from 'react-router'
import { DEMO, vaiAlLogin } from './api/client'
import { esci, haRuolo, RUOLI_ANAGRAFICA, RUOLI_ASSISTENTE, RUOLI_KPI, useUtente, type Ruolo } from './api/utente'
import DemoBanner from './components/DemoBanner'
import RichiedeRuolo from './components/RichiedeRuolo'
import NotFoundPage from './pages/NotFoundPage'
import './App.css'

// Struttura comune a tutte le pagine: barra, avviso della demo, contenuto della rotta
function Layout() {
  const utente = useUtente()
  const vedeKpi = haRuolo(utente, RUOLI_KPI)

  return (
    <>
      <header className="barra">
        <strong>Retail Analytics</strong>
        {/* Fase 7: solo le voci consentite al ruolo. Il controllo vero resta sul server. */}
        <nav>
          {vedeKpi && <NavLink to="/dashboard">Dashboard</NavLink>}
          {vedeKpi && <NavLink to="/omnicanale">Omnicanale</NavLink>}
          {haRuolo(utente, RUOLI_ASSISTENTE) && <NavLink to="/assistente">Assistente</NavLink>}
          {haRuolo(utente, RUOLI_ANAGRAFICA) && <NavLink to="/negozi">Negozi</NavLink>}
          <NavLink to="/shop" end>
            Cassa e online
          </NavLink>
        </nav>
        {!DEMO && utente && (
          <div className="utente">
            {utente.authenticated ? (
              <>
                <span>{utente.username}</span>
                <button type="button" className="link" onClick={() => void esci()}>
                  Esci
                </button>
              </>
            ) : (
              <button type="button" className="link" onClick={vaiAlLogin}>
                Accedi
              </button>
            )}
          </div>
        )}
      </header>

      {DEMO && <DemoBanner />}

      <main className="contenitore">
        <Outlet />
      </main>
    </>
  )
}

// La pagina iniziale dipende dal ruolo: dashboard per chi vede i KPI, cassa e negozio online per gli altri
function Inizio() {
  const utente = useUtente()
  if (utente === null) return <p>Caricamento...</p>
  return <Navigate to={haRuolo(utente, RUOLI_KPI) ? '/dashboard' : '/shop'} replace />
}

type Modulo = { default: ComponentType }

// Ogni pagina è un file separato, scaricato solo quando si visita il suo indirizzo (code splitting):
// la cassa non scarica la libreria dei grafici. "ruoli" protegge la pagina lato interfaccia.
function pagina(carica: () => Promise<Modulo>, ruoli?: Ruolo[]) {
  return async () => {
    const { default: Pagina } = await carica()
    return {
      Component: ruoli
        ? () => (
            <RichiedeRuolo ruoli={ruoli}>
              <Pagina />
            </RichiedeRuolo>
          )
        : Pagina,
    }
  }
}

// /app/ in sviluppo e nel JAR, /<repository>/ nella demo su GitHub Pages
const basename = import.meta.env.BASE_URL.replace(/\/$/, '')

const router = createBrowserRouter(
  [
    {
      element: <Layout />,
      children: [
        { index: true, element: <Inizio /> },
        { path: 'dashboard', lazy: pagina(() => import('./pages/DashboardPage'), RUOLI_KPI) },
        { path: 'omnicanale', lazy: pagina(() => import('./pages/OmnicanalePage'), RUOLI_KPI) },
        { path: 'assistente', lazy: pagina(() => import('./pages/AssistentePage'), RUOLI_ASSISTENTE) },
        { path: 'negozi', lazy: pagina(() => import('./pages/StoresPage'), RUOLI_ANAGRAFICA) },
        // pubbliche: il negozio online è per tutti, la cassa del negozio si attiva solo con il ruolo giusto
        { path: 'shop', lazy: pagina(() => import('./pages/ShopPage')) },
        { path: 'shop/esito', lazy: pagina(() => import('./pages/ShopResultPage')) },
        { path: '*', element: <NotFoundPage /> },
      ],
    },
  ],
  { basename },
)

export default function App() {
  return <RouterProvider router={router} />
}
