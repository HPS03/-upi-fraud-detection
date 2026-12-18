import { useState, type FormEvent } from 'react'
import { useAuth } from '../auth/AuthContext'

export function LoginPage() {
  const { login } = useAuth()
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      await login(username, password)
    } catch (err) {
      setError(err instanceof Error ? err.message : 'Login failed')
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="grid h-full place-items-center p-4">
      <form onSubmit={submit} className="card w-full max-w-sm p-6">
        <div className="mb-5 flex items-center gap-2">
          <span className="grid h-8 w-8 place-items-center rounded-md bg-accent font-bold text-white">₹</span>
          <div>
            <h1 className="font-semibold">UPI Fraud Desk</h1>
            <p className="text-xs text-ink-3">Analyst sign-in</p>
          </div>
        </div>
        <label className="mb-3 block text-sm">Username
          <input autoFocus value={username} onChange={e => setUsername(e.target.value)} autoComplete="username"
            className="mt-1 block w-full rounded-md border border-line bg-surface px-3 py-2" />
        </label>
        <label className="mb-4 block text-sm">Password
          <input type="password" value={password} onChange={e => setPassword(e.target.value)} autoComplete="current-password"
            className="mt-1 block w-full rounded-md border border-line bg-surface px-3 py-2" />
        </label>
        {error && <p className="mb-3 text-sm text-critical" role="alert">{error}</p>}
        <button disabled={busy} className="w-full rounded-md bg-accent py-2 font-medium text-white disabled:opacity-50">
          {busy ? 'Signing in…' : 'Sign in'}
        </button>
      </form>
    </div>
  )
}
