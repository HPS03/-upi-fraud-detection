export type RiskLevel = 'LOW' | 'MEDIUM' | 'HIGH' | 'CRITICAL'
export type AlertStatus = 'OPEN' | 'FRAUD' | 'SAFE' | 'ESCALATED'
export type ActionType = 'MARK_FRAUD' | 'MARK_SAFE' | 'ESCALATE'

export interface User { username: string; fullName: string; role: 'ANALYST' | 'ADMIN' }
export interface LoginResponse { token: string; expiresAt: string; user: User }

export interface Reason { ruleCode: string; weight: number; reason: string; details?: Record<string, unknown> }

export interface AlertSummary {
  id: number; txnId: string; payerVpa: string; payeeVpa: string; amount: number
  riskScore: number; riskLevel: RiskLevel; status: AlertStatus; city: string | null; txnType: string
  txnTimestamp: string; createdAt: string; reasons: Reason[]
}

export interface Transaction {
  id: number; txnId: string; payerVpa: string; payeeVpa: string; amount: number; txnType: string
  merchantCategory: string | null; bankCode: string | null; deviceId: string | null; ipAddress: string | null
  latitude: number | null; longitude: number | null; city: string | null; txnTimestamp: string
  riskScore: number; riskLevel: RiskLevel; mlScore: number | null; mlAvailable: boolean
  triggeredRules: string[]; processingMs: number | null; alertId: number | null; alertStatus: AlertStatus | null
}

export interface TopFeature { feature: string; value: number; contribution: number }

export interface AlertDetail {
  alert: AlertSummary
  transaction: Transaction
  ml: { available: boolean; score: number | null; topFeatures: TopFeature[] }
  actions: { id: number; action: ActionType; previousStatus: AlertStatus; newStatus: AlertStatus; note: string | null; analyst: string; createdAt: string }[]
  payerTimeline: Transaction[]
  version: number
}

export interface Page<T> { content: T[]; page: number; size: number; totalElements: number; totalPages: number }

/** Pushed on /topic/alerts. */
export interface AlertMessage {
  alertId: number; txnId: string; payerVpa: string; payeeVpa: string; amount: number; txnType: string; city: string | null
  riskScore: number; riskLevel: RiskLevel; status: AlertStatus; mlScore: number | null; mlAvailable: boolean
  reasons: { ruleCode: string; reason: string; weight: number }[]; txnTimestamp: string; createdAt: string; producedAtMs: number | null
}

/** Pushed on /topic/alert-updates. */
export interface AlertStatusMessage {
  alertId: number; status: AlertStatus; previousStatus: AlertStatus; action: ActionType; analyst: string; note: string | null; at: string
}

export interface CountItem { key: string; count: number }
export interface OverviewStats {
  windowMinutes: number; txnsPerSec: number; alertsPerMin: number; transactions: number; alerts: number; openAlerts: number
  mlAvailability: number; riskDistribution: CountItem[]; topRules: CountItem[]
  topSuspiciousPayees: { payeeVpa: string; alerts: number; distinctPayers: number; totalAmount: number }[]
  fraudByCity: { city: string; alerts: number; confirmedFraud: number }[]
  timeline: { minute: string; transactions: number; alerts: number }[]
}

export interface NetworkNode { id: string; role: 'CENTER' | 'PAYER' | 'PAYEE'; txnCount: number; totalAmount: number; maxRiskScore: number; flagged: boolean }
export interface NetworkLink { source: string; target: string; txnCount: number; totalAmount: number; maxRiskScore: number; flagged: boolean }
export interface Network { center: string; windowMinutes: number; nodes: NetworkNode[]; links: NetworkLink[] }

export interface RuleConfig { ruleCode: string; enabled: boolean; weight: number; params: Record<string, unknown>; description: string; updatedAt: string | null; updatedBy: string | null }

export interface Evaluation {
  windowMinutes: number | null; transactions: number; labelledFraud: number
  overall: { tp: number; fp: number; fn: number; tn: number; precision: number; recall: number; f1: number; falsePositiveRate: number }
  perRule: { rule: string; fired: number; firedOnFraud: number; scenarioTxns: number; scenarioCaught: number; precision: number; recall: number; f1: number }[]
  perScenario: { scenario: string; txns: number; alerted: number; detectionRate: number }[]
  analystLabelled: { markedFraud: number; markedSafe: number; escalated: number; open: number; precision: number }
  mlUnavailableShare: number; note: string
}

export interface ApiErrorBody { status: number; error: string; message: string; fieldErrors?: Record<string, string> }
