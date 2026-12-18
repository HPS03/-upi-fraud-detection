import { createContext, useCallback, useContext, useState, type ReactNode } from 'react'

export interface Toast { id: number; title: string; body?: string; tone: 'critical' | 'info' | 'error'; onClick?: () => void }
const ToastContext = createContext<(t: Omit<Toast, 'id'>) => void>(() => {})
let seq = 0

export function ToastProvider({ children }: { children: ReactNode }) {
  const [toasts, setToasts] = useState<Toast[]>([])
  const push = useCallback((t: Omit<Toast, 'id'>) => {
    const id = ++seq
    setToasts(list => [...list.slice(-3), { ...t, id }])
    setTimeout(() => setToasts(list => list.filter(x => x.id !== id)), t.tone === 'critical' ? 8000 : 4000)
  }, [])
  return (
    <ToastContext.Provider value={push}>
      {children}
      <div className="fixed bottom-4 right-4 z-50 flex w-80 flex-col gap-2" role="status" aria-live="polite">
        {toasts.map(t => (
          <button key={t.id} onClick={() => { t.onClick?.(); setToasts(l => l.filter(x => x.id !== t.id)) }}
            className="card flex gap-3 p-3 text-left shadow-lg">
            <span className={`mt-1 h-2.5 w-2.5 shrink-0 rounded-full ${t.tone === 'critical' ? 'bg-critical' : t.tone === 'error' ? 'bg-serious' : 'bg-accent'}`} />
            <span className="min-w-0">
              <span className="block text-sm font-semibold">{t.title}</span>
              {t.body && <span className="block truncate text-xs text-ink-2">{t.body}</span>}
            </span>
          </button>
        ))}
      </div>
    </ToastContext.Provider>
  )
}

export const useToast = () => useContext(ToastContext)
