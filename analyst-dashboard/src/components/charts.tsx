import { Bar, BarChart, CartesianGrid, Cell, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import type { ReactNode } from 'react'
import { useChartColors } from '../theme/ThemeContext'

/*
 * Chart conventions: thin marks, 4px rounded bar ends, 2px lines, a recessive
 * grid, no dual axes (two measures get two charts), and a hover tooltip on
 * every chart. Single-series charts need no legend: the card title names the
 * series.
 */

function TipBox({ children }: { children: ReactNode }) {
  return <div className="card px-2.5 py-1.5 text-xs shadow-lg">{children}</div>
}

export function LineSeries({ data, x, y, label, formatX, color }: {
  data: Record<string, unknown>[]; x: string; y: string; label: string; formatX: (v: string) => string; color?: string
}) {
  const c = useChartColors()
  return (
    <div className="h-44">
      <ResponsiveContainer width="100%" height="100%">
        <LineChart data={data} margin={{ top: 6, right: 8, left: -12, bottom: 0 }}>
          <CartesianGrid stroke={c.line} vertical={false} />
          <XAxis dataKey={x} tickFormatter={formatX} tick={{ fill: c.ink3, fontSize: 11 }} stroke={c.axis} minTickGap={40} />
          <YAxis tick={{ fill: c.ink3, fontSize: 11 }} stroke={c.axis} allowDecimals={false} width={48} />
          <Tooltip cursor={{ stroke: c.axis }} content={({ active, payload, label: l }) => active && payload?.length ? (
            <TipBox><div className="text-ink-3">{formatX(String(l))}</div><div className="font-semibold text-ink">{Number(payload[0].value).toLocaleString('en-IN')} {label}</div></TipBox>
          ) : null} />
          <Line type="monotone" dataKey={y} stroke={color ?? c.series1} strokeWidth={2} dot={false}
            activeDot={{ r: 4, stroke: c.surface, strokeWidth: 2 }} isAnimationActive={false} />
        </LineChart>
      </ResponsiveContainer>
    </div>
  )
}

export function HBar({ data, label, value, unit, colorFor, height, onClick, extra }: {
  data: Record<string, unknown>[]; label: string; value: string; unit: string; colorFor?: (row: Record<string, unknown>) => string
  height?: number; onClick?: (row: Record<string, unknown>) => void; extra?: (row: Record<string, unknown>) => ReactNode
}) {
  const c = useChartColors()
  return (
    <div style={{ height: height ?? Math.max(120, data.length * 30 + 20) }}>
      <ResponsiveContainer width="100%" height="100%">
        <BarChart data={data} layout="vertical" margin={{ top: 0, right: 40, left: 0, bottom: 0 }} barCategoryGap={4}>
          <CartesianGrid stroke={c.line} horizontal={false} />
          <XAxis type="number" tick={{ fill: c.ink3, fontSize: 11 }} stroke={c.axis} allowDecimals={false} />
          <YAxis type="category" dataKey={label} width={150} tick={{ fill: c.ink2, fontSize: 12 }} stroke={c.axis} interval={0} />
          <Tooltip cursor={{ fill: c.surface2 }} content={({ active, payload }) => {
            const row = active && payload?.[0]?.payload
            return row ? <TipBox><div className="font-semibold text-ink">{String(row[label])}</div>
              <div className="text-ink-2">{Number(row[value]).toLocaleString('en-IN')} {unit}</div>{extra?.(row)}</TipBox> : null
          }} />
          <Bar dataKey={value} radius={[0, 4, 4, 0]} isAnimationActive={false}
            label={{ position: 'right', fill: c.ink2, fontSize: 11 }} cursor={onClick ? 'pointer' : undefined}
            onClick={onClick ? (d: { payload?: Record<string, unknown> }) => d.payload && onClick(d.payload) : undefined}>
            {data.map((row, i) => <Cell key={i} fill={colorFor ? colorFor(row) : c.series1} />)}
          </Bar>
        </BarChart>
      </ResponsiveContainer>
    </div>
  )
}
