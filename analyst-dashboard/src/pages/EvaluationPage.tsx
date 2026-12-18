import { get } from '../api/client'
import type { Evaluation } from '../api/types'
import { Card, Empty, StatTile } from '../components/StatTile'
import { num, pct, ruleLabel } from '../lib/format'
import { usePolling } from '../lib/usePolling'

/** Detection quality vs the simulator's ground truth (simulatedLabel), plus analyst-judged precision. */
export function EvaluationPage() {
  const { data: e, error } = usePolling(() => get<Evaluation>('/api/evaluation'), 15000, [])
  if (!e) return <div className="p-6"><Empty>{error ?? 'Loading…'}</Empty></div>
  const o = e.overall
  return (
    <div className="flex flex-col gap-4 p-4">
      <div>
        <h1 className="text-lg font-semibold">Evaluation</h1>
        <p className="text-xs text-ink-3">{e.note} {num(e.transactions)} transactions, {num(e.labelledFraud)} labelled fraud. Refreshes every 15 s.</p>
      </div>
      <div className="grid grid-cols-2 gap-3 lg:grid-cols-5">
        <StatTile label="Precision" value={pct(o.precision)} sub={`${num(o.tp)} of ${num(o.tp + o.fp)} alerts were fraud`} />
        <StatTile label="Recall" value={pct(o.recall)} sub={`${num(o.tp)} of ${num(o.tp + o.fn)} fraud txns alerted`} />
        <StatTile label="F1" value={o.f1.toFixed(3)} />
        <StatTile label="False-positive rate" value={pct(o.falsePositiveRate, 2)} sub={`${num(o.fp)} of ${num(o.fp + o.tn)} normal txns`} />
        <StatTile label="Analyst precision" value={pct(e.analystLabelled.precision)}
          sub={`${e.analystLabelled.markedFraud} fraud / ${e.analystLabelled.markedSafe} safe marked`} />
      </div>
      <div className="grid grid-cols-1 gap-3 xl:grid-cols-2">
        <Card title="Per rule" subtitle="precision: firings that hit any fraud · recall: share of the rule's own scenario it caught">
          <table className="w-full text-sm">
            <thead className="text-left text-xs text-ink-3"><tr>
              <th className="py-1 font-medium">Rule</th><th className="text-right font-medium">Fired</th>
              <th className="text-right font-medium">Precision</th><th className="text-right font-medium">Recall</th><th className="text-right font-medium">F1</th>
            </tr></thead>
            <tbody className="tabular divide-y divide-line">
              {e.perRule.map(r => (
                <tr key={r.rule}><td className="py-1.5">{ruleLabel(r.rule)}</td><td className="text-right">{num(r.fired)}</td>
                  <td className="text-right">{r.fired ? pct(r.precision) : '–'}</td>
                  <td className="text-right">{r.scenarioTxns ? pct(r.recall) : 'n/a'}</td>
                  <td className="text-right">{r.scenarioTxns && r.fired ? r.f1.toFixed(3) : '–'}</td></tr>
              ))}
            </tbody>
          </table>
        </Card>
        <Card title="Per injected scenario" subtitle="share of each scenario's transactions that became alerts">
          <table className="w-full text-sm">
            <thead className="text-left text-xs text-ink-3"><tr>
              <th className="py-1 font-medium">Scenario</th><th className="text-right font-medium">Txns</th>
              <th className="text-right font-medium">Alerted</th><th className="text-right font-medium">Detection rate</th>
            </tr></thead>
            <tbody className="tabular divide-y divide-line">
              {e.perScenario.map(s => (
                <tr key={s.scenario}><td className="py-1.5">{ruleLabel(s.scenario)}</td><td className="text-right">{num(s.txns)}</td>
                  <td className="text-right">{num(s.alerted)}</td><td className="text-right">{pct(s.detectionRate)}</td></tr>
              ))}
            </tbody>
          </table>
          <p className="mt-2 text-xs text-ink-3">Some labelled txns are undetectable by design: a mule's first 8 payers, or the first two structured payments.</p>
        </Card>
      </div>
    </div>
  )
}
