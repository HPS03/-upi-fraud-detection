package com.upifraud.detector.persistence;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.pipeline.ScoredTransaction;
import com.upifraud.detector.rules.RuleResult;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.List;

/**
 * The hot write path: plain JDBC batch inserts, not JPA.
 *
 * Hibernate silently disables JDBC insert batching for IDENTITY (BIGSERIAL)
 * ids, because it must read each generated id back. At 1,000 TPS that is
 * 1,000 round trips a second. A JDBC batch sends a whole Kafka batch in one go.
 * JPA is still used on the read/admin side, where it pays off.
 *
 * Idempotency: {@code ON CONFLICT (txn_id) DO NOTHING}. A redelivered message
 * reports 0 rows inserted, and no second alert is created for it.
 */
@Repository
public class TransactionWriter {

    private static final String INSERT_TXN = """
            INSERT INTO transactions (txn_id, payer_vpa, payee_vpa, amount, txn_type, merchant_category, bank_code,
                device_id, ip_address, latitude, longitude, city, txn_timestamp, risk_score, risk_level,
                ml_score, ml_available, triggered_rules, processing_ms, simulated_label)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
            ON CONFLICT (txn_id) DO NOTHING
            """;

    private static final String INSERT_ALERT = """
            INSERT INTO alerts (transaction_id, txn_id, payer_vpa, payee_vpa, amount, risk_score, risk_level, ml_top_features)
            SELECT id, txn_id, payer_vpa, payee_vpa, amount, risk_score, risk_level, ?::jsonb
            FROM transactions WHERE txn_id = ?
            ON CONFLICT (transaction_id) DO NOTHING
            RETURNING id, created_at
            """;

    private static final String INSERT_REASON = """
            INSERT INTO alert_reasons (alert_id, rule_code, weight, reason, details) VALUES (?, ?, ?, ?, ?::jsonb)
            """;

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public TransactionWriter(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    /** Persists the batch atomically and returns the alerts that were newly created. */
    @Transactional
    public List<CreatedAlert> persist(List<ScoredTransaction> batch, int processingMs) {
        int[][] counts = jdbc.batchUpdate(INSERT_TXN, batch, 500, (ps, s) -> bindTxn(ps, s, processingMs));
        List<CreatedAlert> alerts = new ArrayList<>();
        int i = 0;
        for (int[] chunk : counts) {
            for (int inserted : chunk) {
                ScoredTransaction s = batch.get(i++);
                // inserted == 0 means duplicate delivery: already stored (and alerted) the first time.
                if (inserted > 0 && s.score().alert()) {
                    createAlert(s).ifPresent(alerts::add);
                }
            }
        }
        return alerts;
    }

    private java.util.Optional<CreatedAlert> createAlert(ScoredTransaction s) {
        List<CreatedAlert> rows = jdbc.query(INSERT_ALERT,
                (rs, n) -> new CreatedAlert(rs.getLong("id"), rs.getTimestamp("created_at").toInstant(), s),
                json(s.ml().topFeatures()), s.event().txnId());
        if (rows.isEmpty()) {
            return java.util.Optional.empty();
        }
        CreatedAlert alert = rows.getFirst();
        List<RuleResult> reasons = s.reasons();
        jdbc.batchUpdate(INSERT_REASON, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int k) throws SQLException {
                RuleResult r = reasons.get(k);
                ps.setLong(1, alert.alertId());
                ps.setString(2, r.ruleCode());
                ps.setDouble(3, Math.round(r.weight() * 100) / 100.0);
                ps.setString(4, r.reason());
                ps.setString(5, json(r.details()));
            }

            @Override
            public int getBatchSize() {
                return reasons.size();
            }
        });
        return java.util.Optional.of(alert);
    }

    private void bindTxn(PreparedStatement ps, ScoredTransaction s, int processingMs) throws SQLException {
        TransactionEvent e = s.event();
        ps.setString(1, e.txnId());
        ps.setString(2, e.payerVpa());
        ps.setString(3, e.payeeVpa());
        ps.setBigDecimal(4, e.amount());
        ps.setString(5, e.txnType().name());
        ps.setString(6, e.merchantCategory());
        ps.setString(7, e.bankCode());
        ps.setString(8, e.deviceId());
        ps.setString(9, e.ipAddress());
        setDouble(ps, 10, e.latitude());
        setDouble(ps, 11, e.longitude());
        ps.setString(12, e.city());
        ps.setObject(13, e.timestamp().atOffset(java.time.ZoneOffset.UTC));
        ps.setInt(14, s.score().riskScore());
        ps.setString(15, s.score().level().name());
        setDouble(ps, 16, s.ml().available() && s.ml().score() != null ? round4(s.ml().score()) : null);
        ps.setBoolean(17, s.ml().available());
        ps.setArray(18, ps.getConnection().createArrayOf("text", s.triggeredRuleCodes().toArray()));
        ps.setInt(19, processingMs);
        ps.setString(20, e.simulatedLabel());
    }

    private static void setDouble(PreparedStatement ps, int idx, Double v) throws SQLException {
        if (v == null) {
            ps.setNull(idx, Types.DOUBLE);
        } else {
            ps.setDouble(idx, v);
        }
    }

    private static double round4(double v) {
        return Math.round(Math.max(0, Math.min(1, v)) * 10_000) / 10_000.0;
    }

    private String json(Object o) {
        try {
            return mapper.writeValueAsString(o);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }
}
