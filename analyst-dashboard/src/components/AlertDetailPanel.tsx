import { useCallback, useEffect, useState } from 'react'
import { Bar, BarChart, Cell, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { Link } from 'react-router-dom'
import { ApiError, get, post } from '../api/client'
import type { ActionType, AlertDetail } from '../api/types'
import { featureLabel, inr, istTime, ruleLabel } from '../lib/format'
import { useChartColors } from '../theme/ThemeContext'
import { RiskBadge, StatusBadge, riskColorVar } from './Badges'
import { Empty } from './StatTile'
import { useToast } from './Toasts'

const ACTIONS: { action: ActionType; label: string; cls: string }[] = [
  { action: 'MARK_FRAUD', label: '✕ Mark fraud', cls: 'bg-critical text-white hover:opacity-90' },
  { action: 'MARK_SAFE', label: '✓ Mark safe', cls: 'border border-line text-ink hover:bg-surface-2' },
  { action: 'ESCALATE', label: '▲ Escalate', cls: 'border border-line text-ink hover:bg-surface-2' },
]

export function AlertDetailPanel({ alertId, refreshKey, onChanged }: {
  alertId: number; refreshKey: number; onChanged: (d: AlertDetail) => void
}) {
  const [detail, setDetail] = useState<AlertDetail | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [note, setNote] = useState('')
  const [busy, setBusy] = useState(false)
  const toast = useToast()

  const load = useCallback(() => {
    get<AlertDetail>(`/api/alerts/${alertId}`).then(d => { setDetail(d); setError(null) })
      .catch(e => setError(e.message))
  }, [alertId])

  useEffect(() => { setDetail(null); setNote(''); load() }, [load])
  useEffect(() => { if (refreshKey) load() }, [refreshKey, load])

  async function act(action: ActionType) {
    setBusy(true)
    try {
      const d = await post<AlertDetail>(`/api/alerts/${alertId}/action`, { action, note: note || undefined })
      setDetail(d)
      setNote('')
      onChanged(d)
    } catch (e) {
      const msg = e instanceof ApiError ? e.message : 'Action failed'
      toast({ tone: 'error', title: 'Could not update alert', body: msg })
      if (e instanceof ApiError && e.status === 409) load()   // someone else changed it: show their version
    } finally {
      setBusy(false)
    }
  }

  if (error) return <Empty>{error}</Empty>
  if (!detail) return <Empty>Loading…</Empty>
  const { alert: a, transaction: t, ml } = detail

  return (
    <div className="flex flex-col gap-4 p-4">
      <header className="flex flex-wrap items-start gap-3">
        <div className="grid h-16 w-16 place-items-center rounded-xl border-2" style={{ borderColor: riskColorVar[a.riskLevel] }}>
          <span className="text-2xl font-bold">{a.riskScore}</span>
        </div>
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-2">
            <h2 className="text-lg font-semibold">{inr(a.amount, 2)}</h2>
            <RiskBadge level={a.riskLevel} />
            <StatusBadge status={a.status} />
          </div>
          <p className="truncate text-sm text-ink-2">
            <Link className="hover:underline" to={`/network?vpa=${encodeURIComponent(a.payerVpa)}`}>{a.payerVpa}</Link>
            <span className="text-ink-3"> → </span>
            <Link className="hover:underline" to={`/network?vpa=${encodeURIComponent(a.payeeVpa)}`}>{a.payeeVpa}</Link>
          </p>
          <p className="text-xs text-ink-3">Alert #{a.id} · {t.txnId} · {istTime(t.txnTimestamp, true)} IST</p>
        </div>
      </header>

      <section>
        <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-ink-3">Why it was flagged</h3>
        <ul className="flex flex-col gap-1.5">
          {a.reasons.map(r => (
            <li key={r.ruleCode} className="flex items-start gap-3 rounded-md bg-surface-2 px-3 py-2">
              <span className="tabular mt-0.5 w-10 shrink-0 text-right text-sm font-semibold">+{Math.round(r.weight)}</span>
              <span className="min-w-0">
                <span className="block text-xs font-medium text-ink-3">{ruleLabel(r.ruleCode)}</span>
                <span className="block text-sm">{r.reason}</span>
              </span>
            </li>
          ))}
        </ul>
      </section>

      <section>
        <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-ink-3">ML anomaly model</h3>
        {ml.available && ml.score !== null ? (
          <div className="flex flex-col gap-2">
            <div className="flex items-baseline gap-2">
              <span className="text-xl font-semibold tabular">{Number(ml.score).toFixed(2)}</span>
              <span className="text-xs text-ink-3">Isolation Forest score (normal ≈ 0.45, flagged ≥ 0.60)</span>
            </div>
            {ml.topFeatures.length > 0 ? (
              <ul className="flex flex-col gap-1">
                {ml.topFeatures.map(f => {
                  const max = Math.max(...ml.topFeatures.map(x => x.contribution))
                  return (
                    <li key={f.feature} className="grid grid-cols-[10rem_1fr_4rem] items-center gap-2 text-xs">
                      <span className="text-ink-2">{featureLabel(f.feature)}</span>
                      <span className="h-2 rounded-full bg-surface-2">
                        <span className="block h-2 rounded-full" style={{ width: `${(f.contribution / max) * 100}%`, background: 'var(--series-1)' }} />
                      </span>
                      <span className="tabular text-right text-ink-2">{formatFeature(f.feature, f.value)}</span>
                    </li>
                  )
                })}
              </ul>
            ) : <p className="text-xs text-ink-3">The model saw nothing unusual in this transaction.</p>}
          </div>
        ) : (
          <p className="rounded-md border border-dashed border-line px-3 py-2 text-sm text-ink-2">
            ML service was unavailable. This transaction was scored by rules only (circuit breaker fallback).
          </p>
        )}
      </section>

      <section className="grid grid-cols-2 gap-x-4 gap-y-1.5 text-sm sm:grid-cols-3">
        {([
          ['Type', t.txnType], ['Category', t.merchantCategory], ['Bank', t.bankCode],
          ['City', t.city], ['Device', t.deviceId], ['IP', t.ipAddress],
          ['Location', t.latitude !== null ? `${t.latitude?.toFixed(3)}, ${t.longitude?.toFixed(3)}` : null],
          ['Processed in', t.processingMs !== null ? `${t.processingMs} ms` : null],
        ] as [string, string | null][]).map(([k, v]) => (
          <div key={k} className="min-w-0">
            <div className="text-xs text-ink-3">{k}</div>
            <div className="truncate">{v ?? '–'}</div>
          </div>
        ))}
      </section>

      <section>
        <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-ink-3">Payer's recent transactions</h3>
        <PayerTimeline detail={detail} />
      </section>

      <section className="card p-3">
        <h3 className="mb-2 text-xs font-semibold uppercase tracking-wide text-ink-3">Decision</h3>
        <textarea value={note} onChange={e => setNote(e.target.value)} maxLength={1000} rows={2}
          placeholder="Note for the audit trail (optional)…"
          className="w-full rounded-md border border-line bg-surface p-2 text-sm text-ink placeholder:text-ink-3" />
        <div className="mt-2 flex flex-wrap gap-2">
          {ACTIONS.map(x => (
            <button key={x.action} disabled={busy || a.status === actionStatus(x.action)} onClick={() => act(x.action)}
              className={`rounded-md px-3 py-1.5 text-sm font-medium disabled:cursor-not-allowed disabled:opacity-40 ${x.cls}`}>
              {x.label}
            </button>
          ))}
        </div>
        {detail.actions.length > 0 && (
          <ol className="mt-3 flex flex-col gap-1 border-t border-line pt-2 text-xs text-ink-2">
            {detail.actions.map(x => (
              <li key={x.id}>
                <span className="text-ink-3">{istTime(x.createdAt, true)}</span> · <b className="text-ink">{x.analyst}</b>{' '}
                {x.previousStatus.toLowerCase()} → {x.newStatus.toLowerCase()}{x.note && <> · “{x.note}”</>}
              </li>
            ))}
          </ol>
        )}
      </section>
    </div>
  )
}

function actionStatus(a: ActionType) {
  return a === 'MARK_FRAUD' ? 'FRAUD' : a === 'MARK_SAFE' ? 'SAFE' : 'ESCALATED'
}

function formatFeature(name: string, v: number): string {
  if (name === 'amount_zscore') return `${v.toFixed(1)}σ`
  if (name === 'distance_from_last_km') return `${Math.round(v).toLocaleString('en-IN')} km`
  if (name === 'hour_of_day') return `${String(v).padStart(2, '0')}:00`
  if (name === 'is_new_device') return v ? 'yes' : 'no'
  return String(v)
}

/** Amounts of the payer's recent payments, oldest to newest, coloured by risk level (legend below). */
function PayerTimeline({ detail }: { detail: AlertDetail }) {
  const c = useChartColors()
  const rows = [...detail.payerTimeline].reverse()
  if (rows.length === 0) return <Empty>No history.</Empty>
  const data = rows.map(r => ({ ...r, label: istTime(r.txnTimestamp), current: r.txnId === detail.transaction.txnId }))
  return (
    <div>
      <div className="h-28">
        <ResponsiveContainer width="100%" height="100%">
          <BarChart data={data} margin={{ top: 4, right: 4, left: 4, bottom: 0 }} barCategoryGap={2}>
            <XAxis dataKey="label" hide />
            <YAxis hide />
            <Tooltip cursor={{ fill: c.surface2 }} content={({ active, payload }) => {
              const r = active && payload?.[0]?.payload
              if (!r) return null
              return (
                <div className="card px-2.5 py-1.5 text-xs shadow">
                  <div className="font-semibold">{inr(r.amount)} {r.current && '· this alert'}</div>
                  <div className="text-ink-2">{r.label} IST · to {r.payeeVpa}</div>
                  <div className="text-ink-2">{r.city} · risk {r.riskScore} ({r.riskLevel.toLowerCase()})</div>
                </div>
              )
            }} />
            <Bar dataKey="amount" radius={[4, 4, 0, 0]} isAnimationActive={false}>
              {data.map(d => (
                <Cell key={d.txnId} fill={c.risk[d.riskLevel]} stroke={d.current ? c.ink : 'none'} strokeWidth={d.current ? 2 : 0} />
              ))}
            </Bar>
          </BarChart>
        </ResponsiveContainer>
      </div>
      <div className="mt-1 flex flex-wrap gap-3 text-[11px] text-ink-2">
        {(['LOW', 'MEDIUM', 'HIGH', 'CRITICAL'] as const).map(l => (
          <span key={l} className="flex items-center gap-1"><span className="h-2 w-2 rounded-sm" style={{ background: riskColorVar[l] }} />{l.toLowerCase()}</span>
        ))}
        <span className="flex items-center gap-1"><span className="h-2 w-2 rounded-sm border-2 border-ink" />this alert</span>
      </div>
      <ul className="mt-2 max-h-48 divide-y divide-line overflow-auto text-xs">
        {detail.payerTimeline.map(r => (
          <li key={r.txnId} className={`flex items-center gap-2 py-1 ${r.txnId === detail.transaction.txnId ? 'font-semibold' : ''}`}>
            <span className="tabular w-16 text-ink-3">{istTime(r.txnTimestamp)}</span>
            <span className="tabular w-20 text-right">{inr(r.amount)}</span>
            <span className="min-w-0 flex-1 truncate text-ink-2">{r.payeeVpa}</span>
            <span className="text-ink-3">{r.city}</span>
            <span className="tabular w-8 text-right">{r.riskScore}</span>
          </li>
        ))}
      </ul>
    </div>
  )
}
