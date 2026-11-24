import { createBrowserRouter, Navigate, NavLink, Outlet, RouterProvider } from 'react-router'
import { DEMO } from './api/client'
import DemoBanner from './components/DemoBanner'
import DashboardPage from './pages/DashboardPage'
import NotFoundPage from './pages/NotFoundPage'
import OmnicanalePage from './pages/OmnicanalePage'
import ShopPage from './pages/ShopPage'
import ShopResultPage from './pages/ShopResultPage'
import StoresPage from './pages/StoresPage'
import './App.css'

// Struttura comune a tutte le pagine: barra, avviso della demo, contenuto della rotta
function Layout() {
  return (
    <>
      <header className="barra">
        <strong>Retail Analytics</strong>
        <nav>
          <NavLink to="/dashboard">Dashboard</NavLink>
          <NavLink to="/omnicanale">Omnicanale</NavLink>
          <NavLink to="/negozi">Negozi</NavLink>
          <NavLink to="/shop" end>
            Cassa e online
          </NavLink>
        </nav>
      </header>

      {DEMO && <DemoBanner />}

      <main className="contenitore">
        <Outlet />
      </main>
    </>
  )
}

// /app/ in sviluppo e nel JAR, /<repository>/ nella demo su GitHub Pages
const basename = import.meta.env.BASE_URL.replace(/\/$/, '')

const router = createBrowserRouter(
  [
    {
      element: <Layout />,
      children: [
        { index: true, element: <Navigate to="/dashboard" replace /> },
        { path: 'dashboard', element: <DashboardPage /> },
        { path: 'omnicanale', element: <OmnicanalePage /> },
        { path: 'negozi', element: <StoresPage /> },
        { path: 'shop', element: <ShopPage /> },
        { path: 'shop/esito', element: <ShopResultPage /> },
        { path: '*', element: <NotFoundPage /> },
      ],
    },
  ],
  { basename },
)

export default function App() {
  return <RouterProvider router={router} />
}
