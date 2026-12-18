import { useEffect, useRef } from 'react'
import { useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import { inr } from '../lib/format'
import { playAlertChime } from '../lib/sound'
import { useLive } from '../ws/LiveContext'
import { useToast } from './Toasts'

/** App-wide: CRITICAL alerts get a toast and a chime on every page; other analysts' actions get a quiet toast. */
export function LiveAlertNotifier() {
  const { onAlert, onStatus } = useLive()
  const { user } = useAuth()
  const toast = useToast()
  const navigate = useNavigate()
  const lastChime = useRef(0)

  useEffect(() => onAlert(a => {
    if (a.riskLevel !== 'CRITICAL') return
    toast({
      tone: 'critical',
      title: `Critical alert #${a.alertId} · ${inr(a.amount)}`,
      body: a.reasons[0]?.reason ?? a.payerVpa,
      onClick: () => navigate(`/?alert=${a.alertId}`),
    })
    // At most one chime every 3 s, so a burst of alerts is not a siren.
    if (Date.now() - lastChime.current > 3000) {
      lastChime.current = Date.now()
      playAlertChime()
    }
  }), [onAlert, toast, navigate])

  useEffect(() => onStatus(s => {
    if (s.analyst === user?.username) return
    toast({ tone: 'info', title: `${s.analyst} marked #${s.alertId} ${s.status.toLowerCase()}`, body: s.note ?? undefined })
  }), [onStatus, toast, user])

  return null
}
