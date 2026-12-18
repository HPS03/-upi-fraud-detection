import { useCallback, useEffect, useMemo, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { get, qs } from '../api/client'
import type { AlertMessage, AlertSummary, Page } from '../api/types'
import { AlertDetailPanel } from '../components/AlertDetailPanel'
import { AlertFeed } from '../components/AlertFeed'
import { AlertFilters, DEFAULT_FILTERS, rangeStart, type Filters } from '../components/AlertFilters'
import { Empty } from '../components/StatTile'
import { useLive } from '../ws/LiveContext'

const MAX_FEED = 300

function fromMessage(m: AlertMessage): AlertSummary {
  return {
    id: m.alertId, txnId: m.txnId, payerVpa: m.payerVpa, payeeVpa: m.payeeVpa, amount: m.amount, riskScore: m.riskScore,
    riskLevel: m.riskLevel, status: m.status, city: m.city, txnType: m.txnType, txnTimestamp: m.txnTimestamp,
    createdAt: m.createdAt, reasons: m.reasons,
  }
}

/** Client-side copy of the server filter, so live alerts only enter the feed if they would match a reload. */
function matches(a: AlertSummary, f: Filters): boolean {
  if (f.riskLevels.length && !f.riskLevels.includes(a.riskLevel)) return false
  if (f.status !== 'ALL' && a.status !== f.status) return false
  if (f.rule && !a.reasons.some(r => r.ruleCode === f.rule)) return false
  const v = f.vpa.trim().toLowerCase()
  if (v && !a.payerVpa.toLowerCase().startsWith(v) && !a.payeeVpa.toLowerCase().startsWith(v)) return false
  return true
}

function sortAlerts(list: AlertSummary[], sort: Filters['sort']) {
  return [...list].sort((x, y) => sort === 'risk'
    ? y.riskScore - x.riskScore || y.createdAt.localeCompare(x.createdAt)
    : y.createdAt.localeCompare(x.createdAt))
}

export function AlertsPage() {
  const [params, setParams] = useSearchParams()
  const selectedId = params.get('alert') ? Number(params.get('alert')) : null
  const [filters, setFilters] = useState<Filters>(DEFAULT_FILTERS)
  const [alerts, setAlerts] = useState<AlertSummary[]>([])
  const [total, setTotal] = useState(0)
  const [loading, setLoading] = useState(true)
  const [fresh, setFresh] = useState<Set<number>>(new Set())
  const [refreshKey, setRefreshKey] = useState(0)
  const [now, setNow] = useState(Date.now())
  const { onAlert, onStatus } = useLive()

  useEffect(() => { const t = setInterval(() => setNow(Date.now()), 5000); return () => clearInterval(t) }, [])

  useEffect(() => {
    setLoading(true)
    get<Page<AlertSummary>>('/api/alerts' + qs({
      riskLevel: filters.riskLevels, status: filters.status === 'ALL' ? undefined : filters.status,
      rule: filters.rule, from: rangeStart(filters.range), vpa: filters.vpa, sort: filters.sort, size: 100,
    })).then(p => { setAlerts(p.content); setTotal(p.totalElements) }).finally(() => setLoading(false))
  }, [filters])

  // Live: new alerts stream in (if they match the filters), sorted into place and briefly highlighted.
  useEffect(() => onAlert(m => {
    const a = fromMessage(m)
    if (!matches(a, filters)) return
    setAlerts(list => list.some(x => x.id === a.id) ? list : sortAlerts([a, ...list], filters.sort).slice(0, MAX_FEED))
    setTotal(t => t + 1)
    setFresh(s => new Set(s).add(a.id))
    setTimeout(() => setFresh(s => { const n = new Set(s); n.delete(a.id); return n }), 1700)
  }), [onAlert, filters])

  // Live: another analyst's decision updates the row (and the open detail panel).
  useEffect(() => onStatus(s => {
    setAlerts(list => list.map(x => x.id === s.alertId ? { ...x, status: s.status } : x))
    if (s.alertId === selectedId) setRefreshKey(k => k + 1)
  }), [onStatus, selectedId])

  const select = useCallback((id: number) => setParams(p => { p.set('alert', String(id)); return p }), [setParams])
  const counts = useMemo(() => ({
    critical: alerts.filter(a => a.riskLevel === 'CRITICAL').length,
    high: alerts.filter(a => a.riskLevel === 'HIGH').length,
  }), [alerts])

  return (
    <div className="flex h-full flex-col gap-3 p-4">
      <AlertFilters value={filters} onChange={setFilters} />
      <div className="grid min-h-0 flex-1 grid-cols-1 gap-3 lg:grid-cols-[minmax(22rem,30rem)_1fr]">
        <section className="card flex min-h-80 flex-col overflow-hidden">
          <header className="flex items-center gap-3 border-b border-line px-4 py-2 text-xs text-ink-2">
            <span><b className="tabular text-ink">{total.toLocaleString('en-IN')}</b> alerts</span>
            <span>{counts.critical} critical · {counts.high} high in view</span>
            {loading && <span className="ml-auto text-ink-3">Loading…</span>}
          </header>
          <div className="min-h-0 flex-1 overflow-auto">
            <AlertFeed alerts={alerts} selectedId={selectedId} onSelect={select} fresh={fresh} now={now} />
          </div>
        </section>
        <section className="card min-h-80 overflow-auto">
          {selectedId
            ? <AlertDetailPanel key={selectedId} alertId={selectedId} refreshKey={refreshKey}
                onChanged={d => setAlerts(list => list.map(x => x.id === d.alert.id ? { ...x, status: d.alert.status } : x))} />
            : <Empty>Select an alert to see why it was flagged.</Empty>}
        </section>
      </div>
    </div>
  )
}
