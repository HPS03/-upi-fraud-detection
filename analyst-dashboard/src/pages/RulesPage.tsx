import { useEffect, useState } from 'react'
import { ApiError, get, put } from '../api/client'
import type { RuleConfig } from '../api/types'
import { Empty } from '../components/StatTile'
import { useToast } from '../components/Toasts'
import { istTime, ruleLabel } from '../lib/format'

/** ADMIN: tune rule weights and thresholds live. The detector picks changes up immediately (cache refresh on commit). */
export function RulesPage() {
  const [rules, setRules] = useState<RuleConfig[] | null>(null)
  const [saved, setSaved] = useState<string>('')
  const [busy, setBusy] = useState(false)
  const toast = useToast()

  const load = () => get<RuleConfig[]>('/api/admin/rules').then(r => { setRules(r); setSaved(JSON.stringify(r)) })
  useEffect(() => { void load() }, [])

  if (!rules) return <div className="p-6"><Empty>Loading…</Empty></div>
  const dirty = JSON.stringify(rules) !== saved
  const update = (code: string, patch: Partial<RuleConfig>) => setRules(rs => rs!.map(r => r.ruleCode === code ? { ...r, ...patch } : r))
  const setParam = (code: string, key: string, value: unknown) =>
    setRules(rs => rs!.map(r => r.ruleCode === code ? { ...r, params: { ...r.params, [key]: value } } : r))

  async function save() {
    setBusy(true)
    try {
      const res = await put<RuleConfig[]>('/api/admin/rules', {
        rules: rules!.map(r => ({ ruleCode: r.ruleCode, enabled: r.enabled, weight: Number(r.weight), params: r.params })),
      })
      setRules(res)
      setSaved(JSON.stringify(res))
      toast({ tone: 'info', title: 'Rules saved', body: 'Scoring uses the new settings from the next batch.' })
    } catch (e) {
      toast({ tone: 'error', title: 'Save failed', body: e instanceof ApiError ? e.message : String(e) })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="flex flex-col gap-3 p-4">
      <div className="flex items-center gap-3">
        <h1 className="text-lg font-semibold">Rule configuration</h1>
        <span className="text-xs text-ink-3">Score = sum of fired rule weights + up to 40 ML points. Alert at ≥ 40.</span>
        <button onClick={() => { void load() }} disabled={!dirty || busy} className="ml-auto rounded-md border border-line px-3 py-1.5 text-sm disabled:opacity-40">Discard</button>
        <button onClick={save} disabled={!dirty || busy} className="rounded-md bg-accent px-3 py-1.5 text-sm font-medium text-white disabled:opacity-40">Save changes</button>
      </div>
      <div className="grid grid-cols-1 gap-3 xl:grid-cols-2">
        {rules.map(r => (
          <section key={r.ruleCode} className={`card p-4 ${r.enabled ? '' : 'opacity-60'}`}>
            <header className="flex items-start gap-3">
              <div className="min-w-0 flex-1">
                <h2 className="font-semibold">{ruleLabel(r.ruleCode)} <span className="text-xs font-normal text-ink-3">{r.ruleCode}</span></h2>
                <p className="text-xs text-ink-2">{r.description}</p>
              </div>
              <label className="flex items-center gap-1.5 text-sm">
                <input type="checkbox" checked={r.enabled} onChange={e => update(r.ruleCode, { enabled: e.target.checked })} /> Enabled
              </label>
            </header>
            <div className="mt-3 flex flex-wrap items-end gap-3">
              <label className="text-xs text-ink-3">Weight (points)
                <input type="number" min={0} max={100} value={r.weight}
                  onChange={e => update(r.ruleCode, { weight: Number(e.target.value) })}
                  className="mt-0.5 block w-24 rounded-md border border-line bg-surface px-2 py-1 text-sm text-ink" />
              </label>
              {Object.entries(r.params).map(([k, v]) => (
                <label key={k} className="text-xs text-ink-3">{k}
                  {typeof v === 'boolean'
                    ? <input type="checkbox" checked={v} onChange={e => setParam(r.ruleCode, k, e.target.checked)} className="mt-1.5 block" />
                    : typeof v === 'number'
                      ? <input type="number" min={0} value={v} onChange={e => setParam(r.ruleCode, k, Number(e.target.value))}
                          className="mt-0.5 block w-28 rounded-md border border-line bg-surface px-2 py-1 text-sm text-ink" />
                      : Array.isArray(v)
                        ? <input value={v.join(',')} onChange={e => setParam(r.ruleCode, k, e.target.value.split(',').map(x => Number(x.trim())).filter(x => !Number.isNaN(x)))}
                            className="mt-0.5 block w-44 rounded-md border border-line bg-surface px-2 py-1 text-sm text-ink" />
                        : <input value={String(v)} onChange={e => setParam(r.ruleCode, k, e.target.value)}
                            className="mt-0.5 block w-36 rounded-md border border-line bg-surface px-2 py-1 text-sm text-ink" />}
                </label>
              ))}
            </div>
            {r.updatedAt && <p className="mt-2 text-[11px] text-ink-3">Last changed {istTime(r.updatedAt, true)} IST{r.updatedBy && ` by ${r.updatedBy}`}</p>}
          </section>
        ))}
      </div>
    </div>
  )
}
