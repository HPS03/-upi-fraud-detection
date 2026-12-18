package com.upifraud.detector;

import org.junit.jupiter.api.Test;
import com.upifraud.detector.it.IntegrationTestBase;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Boots the app against a real Postgres (Testcontainers) so Flyway runs the
 * actual migrations. An embedded H2 database would not catch PG-specific
 * features we rely on: TEXT[], JSONB, GIN and partial indexes, TIMESTAMPTZ.
 */
class SchemaMigrationIT extends IntegrationTestBase {

    @Test
    void allTablesAreCreated() {
        List<String> tables = jdbc.queryForList(
                "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
                String.class);

        assertThat(tables).contains(
                "transactions", "alerts", "alert_reasons", "analyst_actions", "rule_config", "users");
    }

    @Test
    void allSevenRulesAreSeeded() {
        List<String> rules = jdbc.queryForList("SELECT rule_code FROM rule_config ORDER BY rule_code", String.class);

        assertThat(rules).containsExactly(
                "COLLECT_SPAM", "HIGH_AMOUNT_NEW_DEVICE", "IMPOSSIBLE_TRAVEL", "MULE_FAN_IN",
                "ODD_HOUR_SPIKE", "ROUND_AMOUNT_PATTERN", "VELOCITY");
        Integer maxTxns = jdbc.queryForObject(
                "SELECT (params->>'maxTxns')::int FROM rule_config WHERE rule_code = 'VELOCITY'", Integer.class);
        assertThat(maxTxns).isEqualTo(5);
    }

    @Test
    void seededPasswordsMatchTheDocumentedCredentials() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

        assertThat(encoder.matches("analyst123", passwordHashOf("analyst"))).isTrue();
        assertThat(encoder.matches("admin123", passwordHashOf("admin"))).isTrue();
        assertThat(jdbc.queryForObject("SELECT role FROM users WHERE username = 'admin'", String.class))
                .isEqualTo("ADMIN");
    }

    @Test
    void duplicateTxnIdIsIgnoredWithOnConflict() {
        // This is how the Kafka consumer will stay idempotent under redelivery.
        String insert = """
                INSERT INTO transactions (txn_id, payer_vpa, payee_vpa, amount, txn_type,
                                          txn_timestamp, risk_score, risk_level, triggered_rules)
                VALUES ('T-DUP-1', 'alice@okaxis', 'bob@ybl', 499.00, 'PAY',
                        now(), 72, 'HIGH', ARRAY['VELOCITY'])
                ON CONFLICT (txn_id) DO NOTHING
                """;

        assertThat(jdbc.update(insert)).isEqualTo(1);
        assertThat(jdbc.update(insert)).isZero();
        assertThat(jdbc.queryForObject(
                "SELECT count(*) FROM transactions WHERE txn_id = 'T-DUP-1' AND triggered_rules @> ARRAY['VELOCITY']",
                Integer.class))
                .isEqualTo(1);
    }

    @Test
    void checkConstraintsRejectInvalidData() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO transactions (txn_id, payer_vpa, payee_vpa, amount, txn_type,
                                          txn_timestamp, risk_score, risk_level)
                VALUES ('T-BAD-1', 'a@x', 'b@y', 10, 'PAY', now(), 150, 'HIGH')
                """)).isInstanceOf(DataIntegrityViolationException.class);   // risk_score > 100

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO transactions (txn_id, payer_vpa, payee_vpa, amount, txn_type,
                                          txn_timestamp, risk_score, risk_level)
                VALUES ('T-BAD-2', 'a@x', 'b@y', 10, 'REFUND', now(), 10, 'LOW')
                """)).isInstanceOf(DataIntegrityViolationException.class);   // unknown txn_type
    }

    private String passwordHashOf(String username) {
        return jdbc.queryForObject("SELECT password_hash FROM users WHERE username = ?", String.class, username);
    }
}
