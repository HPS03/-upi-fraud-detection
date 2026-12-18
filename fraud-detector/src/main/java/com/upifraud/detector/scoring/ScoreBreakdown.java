package com.upifraud.detector.scoring;

/** How a risk score was built: kept so the UI can show "rules 45 + ML 18 = 63". */
public record ScoreBreakdown(int riskScore, RiskLevel level, double rulePoints, double mlPoints, boolean alert) {
}
