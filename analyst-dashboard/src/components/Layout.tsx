import { NavLink, Outlet } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { useTheme } from '../theme/ThemeContext'
import { useLive } from '../ws/LiveContext'
import { LiveAlertNotifier } from './LiveAlertNotifier'

const linkCls = ({ isActive }: { isActive: boolean }) =>
  `rounded-md px-3 py-1.5 text-sm font-medium ${isActive ? 'bg-surface-2 text-ink' : 'text-ink-2 hover:bg-surface-2 hover:text-ink'}`

export function Layout() {
  const { user, logout } = useAuth()
  const { theme, toggle } = useTheme()
  const { connected } = useLive()
  return (
    <div className="flex h-full flex-col">
      <LiveAlertNotifier />
      <header className="flex flex-wrap items-center gap-x-6 gap-y-2 border-b border-line bg-surface px-4 py-2.5">
        <div className="flex items-center gap-2">
          <span className="grid h-7 w-7 place-items-center rounded-md bg-accent text-sm font-bold text-white">₹</span>
          <span className="font-semibold">UPI Fraud Desk</span>
        </div>
        <nav className="flex flex-wrap gap-1">
          <NavLink to="/" end className={linkCls}>Alerts</NavLink>
          <NavLink to="/overview" className={linkCls}>Overview</NavLink>
          <NavLink to="/network" className={linkCls}>Mule network</NavLink>
          <NavLink to="/evaluation" className={linkCls}>Evaluation</NavLink>
          {user?.role === 'ADMIN' && <NavLink to="/admin/rules" className={linkCls}>Rules</NavLink>}
        </nav>
        <div className="ml-auto flex items-center gap-3 text-sm">
          <span className="flex items-center gap-1.5 text-xs text-ink-2" title="Live WebSocket connection">
            <span className={`h-2 w-2 rounded-full ${connected ? 'bg-good' : 'bg-serious'}`} />
            {connected ? 'Live' : 'Reconnecting…'}
          </span>
          <button onClick={toggle} className="rounded-md border border-line px-2 py-1 text-xs text-ink-2 hover:text-ink"
            aria-label="Toggle theme">{theme === 'dark' ? '☀ Light' : '☾ Dark'}</button>
          <span className="hidden text-ink-2 sm:inline">{user?.fullName} <span className="text-ink-3">({user?.role.toLowerCase()})</span></span>
          <button onClick={logout} className="text-xs text-ink-2 hover:text-ink">Sign out</button>
        </div>
      </header>
      <main className="min-h-0 flex-1 overflow-auto">
        <Outlet />
      </main>
    </div>
  )
}
