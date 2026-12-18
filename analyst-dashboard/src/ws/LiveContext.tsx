import { Client, type IMessage } from '@stomp/stompjs'
import { createContext, useContext, useEffect, useRef, useState, type ReactNode } from 'react'
import type { AlertMessage, AlertStatusMessage } from '../api/types'
import { useAuth } from '../auth/AuthContext'

type Listener<T> = (msg: T) => void
interface Live {
  connected: boolean
  onAlert: (fn: Listener<AlertMessage>) => () => void
  onStatus: (fn: Listener<AlertStatusMessage>) => () => void
}

const LiveContext = createContext<Live | null>(null)

/**
 * ONE STOMP connection for the whole app, shared by every page through this
 * context. The JWT goes in the CONNECT frame (browsers can't set headers on
 * the WebSocket handshake). stompjs reconnects automatically every 3 s.
 */
export function LiveProvider({ children }: { children: ReactNode }) {
  const { token } = useAuth()
  const [connected, setConnected] = useState(false)
  const alertListeners = useRef(new Set<Listener<AlertMessage>>())
  const statusListeners = useRef(new Set<Listener<AlertStatusMessage>>())

  useEffect(() => {
    if (!token) return
    const scheme = location.protocol === 'https:' ? 'wss' : 'ws'
    const client = new Client({
      brokerURL: `${scheme}://${location.host}/ws`,
      connectHeaders: { Authorization: `Bearer ${token}` },
      reconnectDelay: 3000,
      heartbeatIncoming: 10000,
      heartbeatOutgoing: 10000,
    })
    const fanOut = <T,>(set: Set<Listener<T>>) => (m: IMessage) => {
      const body = JSON.parse(m.body) as T
      set.forEach(fn => fn(body))
    }
    client.onConnect = () => {
      setConnected(true)
      client.subscribe('/topic/alerts', fanOut(alertListeners.current))
      client.subscribe('/topic/alert-updates', fanOut(statusListeners.current))
    }
    client.onWebSocketClose = () => setConnected(false)
    client.onStompError = () => setConnected(false)
    client.activate()
    return () => { void client.deactivate() }
  }, [token])

  const value: Live = {
    connected,
    onAlert: fn => { alertListeners.current.add(fn); return () => { alertListeners.current.delete(fn) } },
    onStatus: fn => { statusListeners.current.add(fn); return () => { statusListeners.current.delete(fn) } },
  }
  return <LiveContext.Provider value={value}>{children}</LiveContext.Provider>
}

export function useLive(): Live {
  const ctx = useContext(LiveContext)
  if (!ctx) throw new Error('useLive outside LiveProvider')
  return ctx
}
