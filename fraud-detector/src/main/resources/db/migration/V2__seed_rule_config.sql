-- =============================================================================
-- V2: default rule configuration.
--
-- Weights are "points" added to the score when a rule fires:
--   riskScore = min(100, sum(weights of triggered rules) + mlPoints)
-- where mlPoints is 0-40 (see RiskScorer / README). Levels: LOW < 40 <= MEDIUM
-- < 60 <= HIGH < 80 <= CRITICAL, and an alert is raised at >= 40.
--
-- Strong signals (weight >= 40) alert on their own. Weak signals (30) alert
-- only together with another rule or an anomalous ML score, which keeps their
-- false positives out of the analyst queue.
--
-- Every time-based param is in seconds; every amount is in INR.
-- =============================================================================

INSERT INTO rule_config (rule_code, weight, params, description) VALUES
('VELOCITY', 45,
 '{"maxTxns": 5, "windowSeconds": 60}',
 'More than maxTxns transactions from one payer VPA within windowSeconds.'),

('HIGH_AMOUNT_NEW_DEVICE', 50,
 '{"amountThreshold": 20000}',
 'First transaction seen from a new deviceId for this payer AND amount above amountThreshold.'),

-- minDistanceKm guards against GPS/IP-geolocation jitter: two pings 2 km apart
-- and 5 seconds apart imply 1,440 km/h but are obviously not fraud.
('IMPOSSIBLE_TRAVEL', 60,
 '{"maxSpeedKmh": 500, "minDistanceKm": 50}',
 'Distance/time between consecutive transactions of a payer implies travel faster than maxSpeedKmh.'),

-- p2pOnly: big merchants legitimately receive from thousands of payers; mules
-- are personal accounts, so the rule only looks at P2P receipts.
('MULE_FAN_IN', 55,
 '{"maxDistinctPayers": 8, "windowSeconds": 600, "p2pOnly": true}',
 'A personal (P2P) payee VPA receives money from more than maxDistinctPayers distinct payers within windowSeconds.'),

-- Hours are evaluated in IST, not UTC, because "odd hour" is a user-local concept.
-- minAmount stops ₹50 instead of ₹5 at 3 AM (10x average) from firing, and
-- minHistory skips users without enough history for a meaningful average.
('ODD_HOUR_SPIKE', 30,
 '{"startHour": 1, "endHour": 5, "amountMultiplier": 5, "minAmount": 5000, "minHistory": 5, "timezone": "Asia/Kolkata"}',
 'Transaction between startHour and endHour (local time) with amount above amountMultiplier x the payer''s average.'),

-- Structuring: amounts just under common UPI / bank limits, repeated.
-- Weight 40 (alerts on its own): started at 30, raised after the evaluation
-- showed 100% precision but 0 alerts (it never crossed the threshold alone).
('ROUND_AMOUNT_PATTERN', 40,
 '{"limits": [10000, 50000, 100000], "marginInr": 100, "minRepeats": 3, "windowSeconds": 3600}',
 'At least minRepeats amounts within marginInr below a common limit (e.g. ₹9,999, ₹49,999) within windowSeconds.'),

('COLLECT_SPAM', 45,
 '{"maxDistinctPayees": 10, "windowSeconds": 600}',
 'One VPA sends COLLECT requests to more than maxDistinctPayees distinct users within windowSeconds.');
