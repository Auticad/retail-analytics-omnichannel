import { useState, type ComponentType } from 'react'
import { createBrowserRouter, Navigate, NavLink, Outlet, RouterProvider } from 'react-router'
import {
  IconBuildingStore,
  IconChartDots,
  IconChartLine,
  IconDatabase,
  IconDiscount,
  IconLayoutDashboard,
  IconLogin,
  IconLogout,
  IconMessageChatbot,
  IconPackages,
  IconShoppingCart,
} from '@tabler/icons-react'
import { DEMO, vaiAlLogin } from './api/client'
import {
  esci,
  haRuolo,
  RUOLI_ANAGRAFICA,
  RUOLI_ASSISTENTE,
  RUOLI_DATI_GREZZI,
  RUOLI_KPI,
  useUtente,
  type Ruolo,
} from './api/utente'
import DemoBanner from './components/DemoBanner'
import RichiedeRuolo from './components/RichiedeRuolo'
import NotFoundPage from './pages/NotFoundPage'
import './App.css'

// Restyling con Tabler: una voce del menu. NavLink aggiunge da solo la classe "active" alla voce della pagina aperta.
function Voce({ a, icona, testo, fine }: { a: string; icona: ComponentType<{ size?: number }>; testo: string; fine?: boolean }) {
  const Icona = icona
  return (
    <li className="nav-item">
      <NavLink to={a} end={fine} className="nav-link">
        <span className="nav-link-icon">
          <Icona size={20} />
        </span>
        <span className="nav-link-title">{testo}</span>
      </NavLink>
    </li>
  )
}

// Struttura comune a tutte le pagine, secondo il layout "navbar orizzontale" di Tabler:
// barra in alto con marchio, menu e utente; avviso della demo; contenuto della rotta; piè di pagina
function Layout() {
  const utente = useUtente()
  const vedeKpi = haRuolo(utente, RUOLI_KPI)
  // Menu compresso sugli schermi stretti: aperto e chiuso con lo stato di React, senza il JavaScript di Bootstrap
  const [menuAperto, setMenuAperto] = useState(false)

  return (
    <div className="page">
      <header className="navbar navbar-expand-md d-print-none">
        <div className="container-xl">
          <button
            type="button"
            className="navbar-toggler"
            aria-label="Apri il menu"
            aria-expanded={menuAperto}
            onClick={() => setMenuAperto((aperto) => !aperto)}
          >
            <span className="navbar-toggler-icon" />
          </button>
          <span className="navbar-brand pe-0 pe-md-3">Retail Analytics</span>

          {!DEMO && utente && (
            <div className="navbar-nav flex-row order-md-last align-items-center gap-2">
              {utente.authenticated ? (
                <>
                  <span className="text-secondary d-none d-sm-inline">{utente.username}</span>
                  <button type="button" className="btn btn-sm" onClick={() => void esci()}>
                    <IconLogout size={18} className="me-1" />
                    Esci
                  </button>
                </>
              ) : (
                <button type="button" className="btn btn-sm btn-primary" onClick={vaiAlLogin}>
                  <IconLogin size={18} className="me-1" />
                  Accedi
                </button>
              )}
            </div>
          )}

          {/* Fase 7: solo le voci consentite al ruolo. Il controllo vero resta sul server. */}
          <div className={`collapse navbar-collapse${menuAperto ? ' show' : ''}`} onClick={() => setMenuAperto(false)}>
            <ul className="navbar-nav">
              {vedeKpi && <Voce a="/dashboard" icona={IconLayoutDashboard} testo="Dashboard" />}
              {vedeKpi && <Voce a="/omnicanale" icona={IconChartDots} testo="Omnicanale" />}
              {vedeKpi && <Voce a="/previsioni" icona={IconChartLine} testo="Previsioni" />}
              {vedeKpi && <Voce a="/assortimento" icona={IconPackages} testo="Assortimento" />}
              {vedeKpi && <Voce a="/saldi" icona={IconDiscount} testo="Saldi" />}
              {haRuolo(utente, RUOLI_ASSISTENTE) && (
                <Voce a="/assistente" icona={IconMessageChatbot} testo="Assistente" />
              )}
              {haRuolo(utente, RUOLI_DATI_GREZZI) && (
                <Voce a="/dati-grezzi" icona={IconDatabase} testo="Dati grezzi" />
              )}
              {haRuolo(utente, RUOLI_ANAGRAFICA) && <Voce a="/negozi" icona={IconBuildingStore} testo="Negozi" />}
              <Voce a="/shop" icona={IconShoppingCart} testo="Cassa e online" fine />
            </ul>
          </div>
        </div>
      </header>

      <div className="page-wrapper">
        {DEMO && <DemoBanner />}

        <div className="page-body">
          <main className="container-xl contenitore">
            <Outlet />
          </main>
        </div>

        <footer className="footer footer-transparent d-print-none">
          <div className="container-xl text-secondary">
            Retail Analytics · interfaccia basata su{' '}
            <a href="https://tabler.io" target="_blank" rel="noreferrer">
              Tabler
            </a>{' '}
            (licenza MIT)
          </div>
        </footer>
      </div>
    </div>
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
        { path: 'previsioni', lazy: pagina(() => import('./pages/PrevisioniPage'), RUOLI_KPI) },
        { path: 'assortimento', lazy: pagina(() => import('./pages/AssortimentoPage'), RUOLI_KPI) },
        { path: 'saldi', lazy: pagina(() => import('./pages/SaldiPage'), RUOLI_KPI) },
        { path: 'assistente', lazy: pagina(() => import('./pages/AssistentePage'), RUOLI_ASSISTENTE) },
        { path: 'dati-grezzi', lazy: pagina(() => import('./pages/DatiGrezziPage'), RUOLI_DATI_GREZZI) },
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
