import { useEffect, useState } from 'react'
import type { AlertStatus, RiskLevel } from '../api/types'
import { ruleLabel } from '../lib/format'

export interface Filters {
  riskLevels: RiskLevel[]
  status: AlertStatus | 'ALL'
  rule: string
  range: '15m' | '1h' | '24h' | '7d' | 'all'
  vpa: string
  sort: 'risk' | 'recent'
}

export const DEFAULT_FILTERS: Filters = { riskLevels: [], status: 'OPEN', rule: '', range: '24h', vpa: '', sort: 'risk' }
export const RULES = ['VELOCITY', 'HIGH_AMOUNT_NEW_DEVICE', 'IMPOSSIBLE_TRAVEL', 'MULE_FAN_IN', 'ODD_HOUR_SPIKE',
  'ROUND_AMOUNT_PATTERN', 'COLLECT_SPAM', 'ML_ANOMALY']
const LEVELS: RiskLevel[] = ['CRITICAL', 'HIGH', 'MEDIUM']
const RANGE_MS: Record<Filters['range'], number | null> = { '15m': 9e5, '1h': 3.6e6, '24h': 8.64e7, '7d': 6.048e8, all: null }

export function rangeStart(range: Filters['range']): string | undefined {
  const ms = RANGE_MS[range]
  return ms === null ? undefined : new Date(Date.now() - ms).toISOString()
}

const select = 'rounded-md border border-line bg-surface px-2 py-1.5 text-sm text-ink'

/** All filters in one row above the feed. The VPA search is debounced. */
export function AlertFilters({ value, onChange }: { value: Filters; onChange: (f: Filters) => void }) {
  const [vpa, setVpa] = useState(value.vpa)
  useEffect(() => {
    const t = setTimeout(() => { if (vpa !== value.vpa) onChange({ ...value, vpa }) }, 350)
    return () => clearTimeout(t)
  }, [vpa, value, onChange])

  const toggleLevel = (l: RiskLevel) => onChange({
    ...value, riskLevels: value.riskLevels.includes(l) ? value.riskLevels.filter(x => x !== l) : [...value.riskLevels, l],
  })

  return (
    <div className="flex flex-wrap items-center gap-2">
      <div className="flex overflow-hidden rounded-md border border-line" role="group" aria-label="Risk level">
        {LEVELS.map(l => (
          <button key={l} onClick={() => toggleLevel(l)} aria-pressed={value.riskLevels.includes(l)}
            className={`px-2.5 py-1.5 text-xs font-medium ${value.riskLevels.includes(l) ? 'bg-surface-2 text-ink' : 'text-ink-2'} border-r border-line last:border-r-0`}>
            {value.riskLevels.includes(l) ? '✓ ' : ''}{l[0] + l.slice(1).toLowerCase()}
          </button>
        ))}
      </div>
      <select className={select} value={value.status} aria-label="Status"
        onChange={e => onChange({ ...value, status: e.target.value as Filters['status'] })}>
        <option value="OPEN">Open</option>
        <option value="ESCALATED">Escalated</option>
        <option value="FRAUD">Marked fraud</option>
        <option value="SAFE">Marked safe</option>
        <option value="ALL">All statuses</option>
      </select>
      <select className={select} value={value.rule} aria-label="Rule" onChange={e => onChange({ ...value, rule: e.target.value })}>
        <option value="">All rules</option>
        {RULES.map(r => <option key={r} value={r}>{ruleLabel(r)}</option>)}
      </select>
      <select className={select} value={value.range} aria-label="Time range"
        onChange={e => onChange({ ...value, range: e.target.value as Filters['range'] })}>
        <option value="15m">Last 15 min</option>
        <option value="1h">Last hour</option>
        <option value="24h">Last 24 h</option>
        <option value="7d">Last 7 days</option>
        <option value="all">All time</option>
      </select>
      <input className={`${select} w-52`} placeholder="Search VPA (prefix)…" value={vpa} onChange={e => setVpa(e.target.value)}
        aria-label="Search VPA" />
      <select className={`${select} ml-auto`} value={value.sort} aria-label="Sort"
        onChange={e => onChange({ ...value, sort: e.target.value as Filters['sort'] })}>
        <option value="risk">Riskiest first</option>
        <option value="recent">Newest first</option>
      </select>
    </div>
  )
}
