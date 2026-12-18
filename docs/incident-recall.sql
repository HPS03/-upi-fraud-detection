-- Incident-level recall: was each injected ATTACK caught at least once?
-- Transaction-level recall undercounts multi-step attacks by design: a velocity
-- burst's first 5 payments, a mule's first 8 payers and a spammer's first 10
-- requests cannot be flagged by a "more than N" rule. Fraud teams care
-- whether any transaction in the group raised an alert. This does not measure prevention.
--
-- An incident is grouped by the actor each scenario revolves around:
--   VELOCITY / ROUND_AMOUNT_PATTERN -> the compromised payer
--   MULE_FAN_IN                     -> the mule (payee of the fan-in, payer of the cash-out)
--   COLLECT_SPAM                    -> the requester (payee)
--   single-transaction scenarios    -> the transaction itself
--
--   docker compose exec -T postgres psql -U upifraud -d upifraud -f - < docs/incident-recall.sql
WITH labelled AS (
    SELECT t.simulated_label AS scenario,
           CASE t.simulated_label
               WHEN 'VELOCITY' THEN t.payer_vpa
               WHEN 'ROUND_AMOUNT_PATTERN' THEN t.payer_vpa
               WHEN 'COLLECT_SPAM' THEN t.payee_vpa
               WHEN 'MULE_FAN_IN' THEN CASE WHEN t.payee_vpa LIKE 'mule%' THEN t.payee_vpa ELSE t.payer_vpa END
               ELSE t.txn_id
           END AS incident,
           a.id IS NOT NULL AS alerted,
           t.created_at
    FROM transactions t LEFT JOIN alerts a ON a.transaction_id = t.id
    WHERE t.simulated_label IS NOT NULL
), incidents AS (
    SELECT scenario, incident, bool_or(alerted) AS caught, count(*) AS txns
    FROM labelled GROUP BY scenario, incident
)
SELECT scenario,
       count(*)                                          AS incidents,
       count(*) FILTER (WHERE caught)                    AS caught,
       round(100.0 * count(*) FILTER (WHERE caught) / count(*), 1) AS incident_recall_pct
FROM incidents GROUP BY scenario
UNION ALL
SELECT 'ALL', count(*), count(*) FILTER (WHERE caught), round(100.0 * count(*) FILTER (WHERE caught) / count(*), 1)
FROM incidents
ORDER BY 1;
