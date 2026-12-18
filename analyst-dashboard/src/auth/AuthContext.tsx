import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { get, post, setUnauthorizedHandler, tokenStore } from '../api/client'
import type { LoginResponse, User } from '../api/types'

interface AuthState {
  user: User | null
  token: string | null
  ready: boolean
  login: (username: string, password: string) => Promise<void>
  logout: () => void
}

const AuthContext = createContext<AuthState | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [token, setToken] = useState<string | null>(tokenStore.get())
  const [user, setUser] = useState<User | null>(null)
  const [ready, setReady] = useState(false)

  const logout = useCallback(() => {
    tokenStore.clear()
    setToken(null)
    setUser(null)
  }, [])

  useEffect(() => setUnauthorizedHandler(logout), [logout])

  // On reload, re-validate a stored token by asking who we are.
  useEffect(() => {
    if (!token) { setReady(true); return }
    get<User>('/api/auth/me').then(setUser).catch(logout).finally(() => setReady(true))
  }, [token, logout])

  const login = useCallback(async (username: string, password: string) => {
    const res = await post<LoginResponse>('/api/auth/login', { username, password })
    tokenStore.set(res.token)
    setUser(res.user)
    setToken(res.token)
  }, [])

  const value = useMemo(() => ({ user, token, ready, login, logout }), [user, token, ready, login, logout])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth(): AuthState {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth outside AuthProvider')
  return ctx
}
