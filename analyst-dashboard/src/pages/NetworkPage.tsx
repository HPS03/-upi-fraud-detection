import { useEffect, useMemo, useRef, useState } from 'react'
import ForceGraph2D, { type ForceGraphMethods, type NodeObject } from 'react-force-graph-2d'
import { useSearchParams } from 'react-router-dom'
import { get } from '../api/client'
import type { Network, NetworkNode } from '../api/types'
import { Card, Empty } from '../components/StatTile'
import { compactInr, inr } from '../lib/format'
import { useChartColors } from '../theme/ThemeContext'

type GNode = NetworkNode & NodeObject

/**
 * Money-flow graph around one VPA: payers on one side flowing into it (the
 * fan-in a mule shows), and its own outgoing payments (the cash-out).
 * Click any node to re-centre on it.
 */
export function NetworkPage() {
  const [params, setParams] = useSearchParams()
  const vpa = params.get('vpa') ?? ''
  const [input, setInput] = useState(vpa)
  const [windowMinutes, setWindow] = useState(1440)
  const [net, setNet] = useState<Network | null>(null)
  const [error, setError] = useState<string | null>(null)
  const box = useRef<HTMLDivElement>(null)
  const graph = useRef<ForceGraphMethods<GNode> | undefined>(undefined)
  const [size, setSize] = useState({ w: 800, h: 520 })
  const c = useChartColors()

  useEffect(() => setInput(vpa), [vpa])
  useEffect(() => {
    if (!vpa) { setNet(null); return }
    setError(null)
    get<Network>(`/api/vpa/${encodeURIComponent(vpa)}/network?windowMinutes=${windowMinutes}`).then(setNet).catch(e => setError(e.message))
  }, [vpa, windowMinutes])

  useEffect(() => {
    const el = box.current
    if (!el) return
    const ro = new ResizeObserver(([e]) => setSize({ w: e.contentRect.width, h: Math.max(420, e.contentRect.height) }))
    ro.observe(el)
    return () => ro.disconnect()
  }, [])

  const data = useMemo(() => net ? {
    nodes: net.nodes.map(n => ({ ...n })) as GNode[],
    links: net.links.map(l => ({ ...l })),
  } : { nodes: [], links: [] }, [net])
  const maxAmount = Math.max(1, ...(net?.links.map(l => Number(l.totalAmount)) ?? [1]))

  const color = (n: GNode) => n.role === 'CENTER' ? (n.flagged ? c.risk.CRITICAL : c.ink) : n.role === 'PAYER' ? c.series1 : c.series2
  const payers = net?.nodes.filter(n => n.role === 'PAYER').length ?? 0
  const payees = net?.nodes.filter(n => n.role === 'PAYEE').length ?? 0

  return (
    <div className="flex h-full flex-col gap-3 p-4">
      <form className="flex flex-wrap items-center gap-2" onSubmit={e => { e.preventDefault(); setParams({ vpa: input.trim() }) }}>
        <h1 className="mr-2 text-lg font-semibold">Mule network</h1>
        <input value={input} onChange={e => setInput(e.target.value)} placeholder="VPA, e.g. mule12345@paytm"
          className="w-80 rounded-md border border-line bg-surface px-2 py-1.5 text-sm" aria-label="VPA" />
        <button className="rounded-md bg-accent px-3 py-1.5 text-sm font-medium text-white">Show</button>
        <select className="rounded-md border border-line bg-surface px-2 py-1.5 text-sm" value={windowMinutes}
          onChange={e => setWindow(Number(e.target.value))} aria-label="Window">
          <option value={60}>Last hour</option><option value={1440}>Last 24 h</option><option value={10080}>Last 7 days</option>
        </select>
      </form>
      <div className="grid min-h-0 flex-1 grid-cols-1 gap-3 lg:grid-cols-[1fr_18rem]">
        <section className="card min-h-[28rem] overflow-hidden" ref={box}>
          {!vpa ? <Empty>Enter a VPA, or open one from an alert or the Overview's mule candidates.</Empty>
            : error ? <Empty>{error}</Empty>
            : !net ? <Empty>Loading…</Empty>
            : net.links.length === 0 ? <Empty>No transactions for {vpa} in this window.</Empty>
            : <ForceGraph2D<GNode>
                ref={graph}
                width={size.w} height={size.h} graphData={data}
                backgroundColor={c.surface}
                nodeId="id"
                nodeVal={n => n.role === 'CENTER' ? 14 : 2 + 4 * Math.sqrt(Number(n.totalAmount) / maxAmount)}
                nodeColor={color}
                nodeLabel={n => `${n.id}\n${n.txnCount} txns · ${inr(Number(n.totalAmount))} · max risk ${n.maxRiskScore}${n.flagged ? ' · flagged' : ''}`}
                linkColor={l => (l as { flagged: boolean }).flagged ? c.risk.CRITICAL : c.axis}
                linkWidth={l => 1 + 3 * Number((l as { totalAmount: number }).totalAmount) / maxAmount}
                linkDirectionalArrowLength={4} linkDirectionalArrowRelPos={0.9}
                linkDirectionalParticles={l => (l as { flagged: boolean }).flagged ? 2 : 0} linkDirectionalParticleWidth={2}
                cooldownTicks={120}
                onEngineStop={() => graph.current?.zoomToFit(400, 80)}
                onNodeClick={n => n.id !== vpa && setParams({ vpa: String(n.id) })}
                nodeCanvasObjectMode={() => 'after'}
                nodeRelSize={3}
                nodeCanvasObject={(n, ctx, scale) => {
                  // Labels stay a constant on-screen size (divide by zoom). With many
                  // nodes only the centre is labelled; hover shows the rest.
                  if (n.role !== 'CENTER' && data.nodes.length > 25) return
                  const px = n.role === 'CENTER' ? 13 : 11
                  ctx.font = `${n.role === 'CENTER' ? 600 : 400} ${px / scale}px system-ui`
                  ctx.fillStyle = n.role === 'CENTER' ? c.ink : c.ink2
                  ctx.textAlign = 'center'
                  ctx.textBaseline = 'top'
                  const r = 3 * Math.sqrt(n.role === 'CENTER' ? 14 : 4)
                  ctx.fillText(String(n.id), n.x ?? 0, (n.y ?? 0) + r + 2 / scale)
                }}
              />}
        </section>
        <aside className="flex flex-col gap-3">
          <Card title="Legend">
            <ul className="flex flex-col gap-1.5 text-sm text-ink-2">
              <li className="flex items-center gap-2"><span className="h-3 w-3 rounded-full" style={{ background: c.risk.CRITICAL }} />Selected VPA (flagged)</li>
              <li className="flex items-center gap-2"><span className="h-3 w-3 rounded-full" style={{ background: c.series1 }} />Payer: sent money to it</li>
              <li className="flex items-center gap-2"><span className="h-3 w-3 rounded-full" style={{ background: c.series2 }} />Payee: received money from it</li>
              <li className="flex items-center gap-2"><span className="h-0.5 w-4" style={{ background: c.risk.CRITICAL }} />Flow with an alert</li>
              <li className="text-xs text-ink-3">Node size and line width scale with the amount.</li>
            </ul>
          </Card>
          {net && net.nodes[0] && (
            <Card title="Summary">
              <dl className="grid grid-cols-2 gap-y-1 text-sm">
                <dt className="text-ink-3">Distinct payers</dt><dd className="tabular text-right">{payers}</dd>
                <dt className="text-ink-3">Distinct payees</dt><dd className="tabular text-right">{payees}</dd>
                <dt className="text-ink-3">Received</dt><dd className="tabular text-right">{compactInr(Number(net.nodes[0].totalAmount))}</dd>
                <dt className="text-ink-3">Max risk</dt><dd className="tabular text-right">{net.nodes[0].maxRiskScore}</dd>
              </dl>
              {payers > 8 && <p className="mt-2 text-xs text-ink-2">⚠ Many distinct payers: classic mule fan-in pattern.</p>}
            </Card>
          )}
        </aside>
      </div>
    </div>
  )
}
