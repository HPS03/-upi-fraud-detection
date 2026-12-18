import type { AlertSummary } from '../api/types'
import { inr, timeAgo } from '../lib/format'
import { RiskBadge, RuleChip, StatusBadge, riskColorVar } from './Badges'
import { Empty } from './StatTile'

export function AlertFeed({ alerts, selectedId, onSelect, fresh, now }: {
  alerts: AlertSummary[]; selectedId: number | null; onSelect: (id: number) => void; fresh: Set<number>; now: number
}) {
  if (alerts.length === 0) return <Empty>No alerts match these filters.</Empty>
  return (
    <ul className="divide-y divide-line">
      {alerts.map(a => (
        <li key={a.id}>
          <button onClick={() => onSelect(a.id)} aria-current={a.id === selectedId}
            className={`relative flex w-full flex-col gap-1 py-2.5 pl-4 pr-3 text-left hover:bg-surface-2 ${a.id === selectedId ? 'bg-surface-2' : ''} ${fresh.has(a.id) ? 'flash' : ''}`}>
            <span className="absolute inset-y-1 left-0 w-1 rounded-r" style={{ background: riskColorVar[a.riskLevel] }} aria-hidden />
            <span className="flex items-center gap-2">
              <RiskBadge level={a.riskLevel} score={a.riskScore} />
              <span className="tabular text-sm font-semibold">{inr(a.amount)}</span>
              <span className="text-xs text-ink-3">#{a.id}</span>
              <span className="ml-auto text-xs text-ink-3">{timeAgo(a.createdAt, now)}</span>
            </span>
            <span className="truncate text-xs text-ink-2">
              {a.payerVpa} <span className="text-ink-3">→</span> {a.payeeVpa}
              {a.city && <span className="text-ink-3"> · {a.city}</span>}
              {a.txnType === 'COLLECT' && <span className="text-ink-3"> · collect</span>}
            </span>
            <span className="flex flex-wrap items-center gap-1">
              {a.reasons.slice(0, 3).map(r => <RuleChip key={r.ruleCode} code={r.ruleCode} />)}
              <span className="ml-auto"><StatusBadge status={a.status} /></span>
            </span>
          </button>
        </li>
      ))}
    </ul>
  )
}
