import { useEffect, useRef, useState } from 'react'

/** Calls `load` now and every `ms` while the tab is visible. Keeps the last good data on errors. */
export function usePolling<T>(load: () => Promise<T>, ms: number, deps: unknown[]) {
  const [data, setData] = useState<T | null>(null)
  const [error, setError] = useState<string | null>(null)
  const loadRef = useRef(load)
  loadRef.current = load

  useEffect(() => {
    let cancelled = false
    const tick = () => {
      if (document.hidden) return
      loadRef.current()
        .then(d => { if (!cancelled) { setData(d); setError(null) } })
        .catch(e => { if (!cancelled) setError(e instanceof Error ? e.message : String(e)) })
    }
    tick()
    const id = setInterval(tick, ms)
    return () => { cancelled = true; clearInterval(id) }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps)

  return { data, error }
}
