import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { get } from '../api/client'
import type { OverviewStats, RiskLevel } from '../api/types'
import { HBar, LineSeries } from '../components/charts'
import { Card, Empty, StatTile } from '../components/StatTile'
import { compactInr, istTime, num, pct, ruleLabel } from '../lib/format'
import { usePolling } from '../lib/usePolling'
import { useChartColors } from '../theme/ThemeContext'

const LEVELS: RiskLevel[] = ['LOW', 'MEDIUM', 'HIGH', 'CRITICAL']
const minute = (iso: string) => istTime(iso).slice(0, 5)

export function OverviewPage() {
  const [windowMinutes, setWindow] = useState(60)
  const { data: s, error } = usePolling(() => get<OverviewStats>(`/api/stats/overview?windowMinutes=${windowMinutes}`), 5000, [windowMinutes])
  const c = useChartColors()
  const navigate = useNavigate()

  if (!s) return <div className="p-6"><Empty>{error ?? 'Loading…'}</Empty></div>
  const risk = LEVELS.map(l => ({ level: l[0] + l.slice(1).toLowerCase(), key: l, count: s.riskDistribution.find(r => r.key === l)?.count ?? 0 }))
  const rules = s.topRules.map(r => ({ rule: ruleLabel(r.key), count: r.count }))

  return (
    <div className="flex flex-col gap-4 p-4">
      <div className="flex flex-wrap items-center gap-2">
        <h1 className="text-lg font-semibold">Overview</h1>
        <span className="text-xs text-ink-3">refreshes every 5 s{error && ` · last refresh failed: ${error}`}</span>
        <select className="ml-auto rounded-md border border-line bg-surface px-2 py-1.5 text-sm" value={windowMinutes}
          onChange={e => setWindow(Number(e.target.value))} aria-label="Window">
          <option value={15}>Last 15 min</option><option value={60}>Last hour</option>
          <option value={240}>Last 4 h</option><option value={1440}>Last 24 h</option>
        </select>
      </div>

      <div className="grid grid-cols-2 gap-3 lg:grid-cols-4">
        <StatTile label="Transactions / sec" value={num(s.txnsPerSec, 1)} sub={`${num(s.transactions)} in window`} />
        <StatTile label="Alerts / min" value={num(s.alertsPerMin, 1)} sub={`${num(s.alerts)} in window · ${pct(s.transactions ? s.alerts / s.transactions : 0, 2)} of txns`} />
        <StatTile label="Open alerts" value={num(s.openAlerts)} sub={<Link className="text-accent hover:underline" to="/">Go to queue →</Link>} />
        <StatTile label="ML availability" value={pct(s.mlAvailability, 1)}
          sub={s.mlAvailability < 0.99 ? '⚠ some txns scored on rules only' : 'last 5 min'} />
      </div>

      <div className="grid grid-cols-1 gap-3 lg:grid-cols-2">
        <Card title="Transactions per minute" subtitle="last 30 minutes">
          <LineSeries data={s.timeline} x="minute" y="transactions" label="txns" formatX={minute} />
        </Card>
        <Card title="Alerts per minute" subtitle="last 30 minutes">
          <LineSeries data={s.timeline} x="minute" y="alerts" label="alerts" formatX={minute} color={c.series2} />
        </Card>
      </div>

      <div className="grid grid-cols-1 gap-3 lg:grid-cols-3">
        <Card title="Risk distribution" subtitle="all scored transactions in window">
          <HBar data={risk} label="level" value="count" unit="txns" colorFor={r => c.risk[r.key as RiskLevel]} height={160} />
        </Card>
        <Card title="Top triggered rules" subtitle="reasons on alerts in window">
          {rules.length ? <HBar data={rules} label="rule" value="count" unit="alerts" /> : <Empty>No alerts yet.</Empty>}
        </Card>
        <Card title="Alerts by city" subtitle="hover for analyst-confirmed fraud">
          {s.fraudByCity.length ? <HBar data={s.fraudByCity} label="city" value="alerts" unit="alerts"
            extra={r => <div className="text-ink-2">{String(r.confirmedFraud)} confirmed fraud</div>} /> : <Empty>No alerts yet.</Empty>}
        </Card>
      </div>

      <Card title="Top suspicious payees (mule candidates)" subtitle="alerted money from the most distinct payers · click to open the network">
        {s.topSuspiciousPayees.length ? (
          <table className="w-full text-sm">
            <thead className="text-left text-xs text-ink-3">
              <tr><th className="py-1 font-medium">Payee VPA</th><th className="font-medium text-right">Distinct payers</th>
                <th className="font-medium text-right">Alerts</th><th className="font-medium text-right">Amount</th><th /></tr>
            </thead>
            <tbody className="tabular divide-y divide-line">
              {s.topSuspiciousPayees.map(p => (
                <tr key={p.payeeVpa} className="cursor-pointer hover:bg-surface-2" onClick={() => navigate(`/network?vpa=${encodeURIComponent(p.payeeVpa)}`)}>
                  <td className="py-1.5">{p.payeeVpa}</td><td className="text-right">{p.distinctPayers}</td>
                  <td className="text-right">{p.alerts}</td><td className="text-right">{compactInr(Number(p.totalAmount))}</td>
                  <td className="text-right text-accent">Network →</td>
                </tr>
              ))}
            </tbody>
          </table>
        ) : <Empty>No payee has alerts from more than one payer yet.</Empty>}
      </Card>
    </div>
  )
}
