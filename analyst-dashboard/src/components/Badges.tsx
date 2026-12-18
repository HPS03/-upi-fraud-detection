import type { AlertStatus, RiskLevel } from '../api/types'
import { ruleLabel } from '../lib/format'

// Risk levels use the reserved STATUS colours and always carry a text label
// (never colour alone), so they stay readable with colour-vision deficiency.
const RISK: Record<RiskLevel, { dot: string; text: string }> = {
  LOW: { dot: 'bg-good', text: 'Low' },
  MEDIUM: { dot: 'bg-warning', text: 'Medium' },
  HIGH: { dot: 'bg-serious', text: 'High' },
  CRITICAL: { dot: 'bg-critical', text: 'Critical' },
}

export const riskColorVar: Record<RiskLevel, string> = {
  LOW: 'var(--good)', MEDIUM: 'var(--warning)', HIGH: 'var(--serious)', CRITICAL: 'var(--critical)',
}

export function RiskBadge({ level, score }: { level: RiskLevel; score?: number }) {
  const r = RISK[level]
  return (
    <span className="inline-flex items-center gap-1.5 rounded-full border border-line bg-surface-2 px-2 py-0.5 text-xs font-medium text-ink">
      <span className={`h-2 w-2 rounded-full ${r.dot}`} aria-hidden />
      {r.text}{score !== undefined && <span className="tabular text-ink-2">· {score}</span>}
    </span>
  )
}

const STATUS: Record<AlertStatus, { label: string; icon: string; cls: string }> = {
  OPEN: { label: 'Open', icon: '●', cls: 'text-ink-2' },
  FRAUD: { label: 'Fraud', icon: '✕', cls: 'text-critical' },
  SAFE: { label: 'Safe', icon: '✓', cls: 'text-[var(--good-ink)]' },
  ESCALATED: { label: 'Escalated', icon: '▲', cls: 'text-serious' },
}

export function StatusBadge({ status }: { status: AlertStatus }) {
  const s = STATUS[status]
  return (
    <span className={`inline-flex items-center gap-1 text-xs font-semibold ${s.cls}`}>
      <span aria-hidden>{s.icon}</span>{s.label}
    </span>
  )
}

export function RuleChip({ code }: { code: string }) {
  return (
    <span className="inline-block rounded border border-line px-1.5 py-0.5 text-[11px] font-medium text-ink-2">
      {ruleLabel(code)}
    </span>
  )
}
