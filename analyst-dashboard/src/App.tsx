import { lazy, Suspense } from 'react'
import { Navigate, Route, Routes } from 'react-router-dom'
import { useAuth } from './auth/AuthContext'
import { Layout } from './components/Layout'
import { AlertsPage } from './pages/AlertsPage'
import { LoginPage } from './pages/LoginPage'
import { LiveProvider } from './ws/LiveContext'

// Chart-heavy pages load on first visit, keeping the alert queue's bundle small.
const OverviewPage = lazy(() => import('./pages/OverviewPage').then(m => ({ default: m.OverviewPage })))
const NetworkPage = lazy(() => import('./pages/NetworkPage').then(m => ({ default: m.NetworkPage })))
const EvaluationPage = lazy(() => import('./pages/EvaluationPage').then(m => ({ default: m.EvaluationPage })))
const RulesPage = lazy(() => import('./pages/RulesPage').then(m => ({ default: m.RulesPage })))

export function App() {
  const { user, ready } = useAuth()
  if (!ready) return null
  if (!user) return <LoginPage />
  return (
    <LiveProvider>
      <Suspense fallback={null}>
      <Routes>
        <Route element={<Layout />}>
          <Route index element={<AlertsPage />} />
          <Route path="overview" element={<OverviewPage />} />
          <Route path="network" element={<NetworkPage />} />
          <Route path="evaluation" element={<EvaluationPage />} />
          {/* Hidden for analysts; the API enforces ADMIN regardless. */}
          <Route path="admin/rules" element={user.role === 'ADMIN' ? <RulesPage /> : <Navigate to="/" />} />
          <Route path="*" element={<Navigate to="/" />} />
        </Route>
      </Routes>
      </Suspense>
    </LiveProvider>
  )
}
