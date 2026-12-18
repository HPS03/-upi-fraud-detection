/** ₹1,50,000: Indian digit grouping. */
export function inr(amount: number | null | undefined, decimals = 0): string {
  if (amount === null || amount === undefined) return '–'
  return '₹' + Number(amount).toLocaleString('en-IN', { minimumFractionDigits: decimals, maximumFractionDigits: decimals })
}

export function compactInr(amount: number): string {
  if (amount >= 1e7) return `₹${(amount / 1e7).toFixed(1)}Cr`
  if (amount >= 1e5) return `₹${(amount / 1e5).toFixed(1)}L`
  if (amount >= 1e3) return `₹${(amount / 1e3).toFixed(1)}k`
  return `₹${Math.round(amount)}`
}

export function num(n: number, digits = 0): string {
  return n.toLocaleString('en-IN', { maximumFractionDigits: digits, minimumFractionDigits: digits })
}

export function pct(n: number, digits = 1): string {
  return `${(n * 100).toFixed(digits)}%`
}

export function timeAgo(iso: string, now = Date.now()): string {
  const s = Math.max(0, Math.round((now - new Date(iso).getTime()) / 1000))
  if (s < 60) return `${s}s ago`
  if (s < 3600) return `${Math.floor(s / 60)}m ago`
  if (s < 86400) return `${Math.floor(s / 3600)}h ago`
  return `${Math.floor(s / 86400)}d ago`
}

export function istTime(iso: string, withDate = false): string {
  return new Date(iso).toLocaleString('en-IN', {
    timeZone: 'Asia/Kolkata', hour: '2-digit', minute: '2-digit', second: '2-digit', hour12: false,
    ...(withDate ? { day: '2-digit', month: 'short' } : {}),
  })
}

export function ruleLabel(code: string): string {
  return ({
    VELOCITY: 'Velocity',
    HIGH_AMOUNT_NEW_DEVICE: 'New device + high amount',
    IMPOSSIBLE_TRAVEL: 'Impossible travel',
    MULE_FAN_IN: 'Mule fan-in',
    ODD_HOUR_SPIKE: 'Odd-hour spike',
    ROUND_AMOUNT_PATTERN: 'Round amounts',
    COLLECT_SPAM: 'Collect spam',
    ML_ANOMALY: 'ML anomaly',
  } as Record<string, string>)[code] ?? code
}

export function featureLabel(f: string): string {
  return ({
    amount_zscore: 'Amount vs usual',
    hour_of_day: 'Hour of day',
    txn_count_10m: 'Txns in last 10 min',
    is_new_device: 'New device',
    distance_from_last_km: 'Distance from last txn',
    payee_fanin_10m: 'Payee fan-in (10 min)',
  } as Record<string, string>)[f] ?? f
}
