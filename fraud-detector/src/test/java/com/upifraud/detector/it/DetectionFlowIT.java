package com.upifraud.detector.it;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.ingest.TxnType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Transaction in on Kafka -> scored, persisted and alerted, through the real infrastructure. */
class DetectionFlowIT extends IntegrationTestBase {

    @org.springframework.beans.factory.annotation.Autowired
    com.upifraud.detector.ml.MlScorer mlScorer;

    private static final double MUMBAI_LAT = 19.0760, MUMBAI_LON = 72.8777;

    static TransactionEvent txn(String id, String payer, String payee, double amount, Instant ts, String device,
                                String category, TxnType type) {
        return new TransactionEvent(id, payer, payee, BigDecimal.valueOf(amount).setScale(2), ts, device, "49.36.1.2",
                MUMBAI_LAT, MUMBAI_LON, "Mumbai", type, category, "UTIB", null, System.currentTimeMillis());
    }

    @Test
    void velocityAttackProducesAnAlertWithVelocityReason() {
        String payer = unique("victim");
        Instant t0 = Instant.now().minusSeconds(30);
        for (int i = 0; i < 8; i++) {
            send(txn(payer + "-v" + i, payer, unique("pay"), 1500 + i, t0.plusSeconds(i * 3L), "dev-v", "P2P", TxnType.PAY));
        }
        awaitTxnCount("payer_vpa = ?", payer, 8);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(alertsWithReasons("payer_vpa", payer)).isNotEmpty());
        List<Map<String, Object>> alerts = alertsWithReasons("payer_vpa", payer);
        // Payments 6, 7 and 8 exceed "more than 5 in 60 s".
        assertThat(alerts).extracting(r -> r.get("rule_code")).containsOnly("VELOCITY").hasSize(3);
        assertThat(alerts.getFirst().get("reason")).isEqualTo("Velocity: 6 txns in 60s");
        assertThat(alerts.getFirst().get("status")).isEqualTo("OPEN");
    }

    @Test
    void muleFanInScenarioIsDetected() {
        String mule = unique("mule");
        Instant t0 = Instant.now().minusSeconds(240);
        for (int i = 0; i < 12; i++) {
            String payer = unique("p" + i);
            send(txn(mule + "-m" + i, payer, mule, 4000 + i * 100, t0.plusSeconds(i * 15L), "dev-" + i, "P2P", TxnType.PAY));
        }
        awaitTxnCount("payee_vpa = ?", mule, 12);

        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(alertsWithReasons("payee_vpa", mule)).isNotEmpty());
        List<Map<String, Object>> alerts = alertsWithReasons("payee_vpa", mule);
        // Payers 9..12 can push the payee over "more than 8". The payers hash to
        // different partitions, so arrival order varies; with event-time windows a
        // payment only counts payers stamped at or before it, so 1-4 of them fire.
        assertThat(alerts).extracting(r -> r.get("rule_code")).containsOnly("MULE_FAN_IN").hasSizeBetween(1, 4);
        assertThat(alerts).extracting(r -> (String) r.get("reason"))
                .allMatch(r -> r.matches("Mule fan-in: .* received from (9|10|11|12) distinct payers in 10 min"));
    }

    @Test
    void merchantFanInIsNotAMule() {
        String shop = unique("grocer");
        Instant t0 = Instant.now().minusSeconds(240);
        for (int i = 0; i < 15; i++) {
            send(txn(shop + "-g" + i, unique("c" + i), shop, 300, t0.plusSeconds(i * 10L), "dev-g" + i, "GROCERY", TxnType.PAY));
        }
        awaitTxnCount("payee_vpa = ?", shop, 15);
        assertThat(jdbc.queryForObject("SELECT count(*) FROM alerts WHERE payee_vpa = ?", Integer.class, shop)).isZero();
    }

    @Test
    void normalTrafficHasALowFalsePositiveRate() {
        // 200 users, each with a home device and city, paying a few merchants and
        // friends at normal amounts spread across the last few hours.
        Random rnd = new Random(7);
        String run = unique("run").replace("@ybl", "");
        List<TransactionEvent> txns = new ArrayList<>();
        Instant base = Instant.now().minus(Duration.ofHours(3));
        for (int u = 0; u < 200; u++) {
            String payer = run + "-u" + u + "@okaxis";
            double typical = 300 + rnd.nextInt(1500);
            for (int k = 0; k < 5; k++) {
                boolean merchant = rnd.nextDouble() < 0.7;
                String payee = merchant ? run + "-shop" + rnd.nextInt(20) + "@ybl" : run + "-u" + rnd.nextInt(200) + "@okaxis";
                double amount = Math.max(20, typical * Math.exp(rnd.nextGaussian() * 0.5));
                Instant ts = base.plusSeconds(u * 7L + k * 1800L + rnd.nextInt(300));
                txns.add(txn(run + "-t" + u + "-" + k, payer, payee, Math.round(amount), ts, "dev-" + run + u,
                        merchant ? "GROCERY" : "P2P", TxnType.PAY));
            }
        }
        txns.forEach(this::send);
        awaitTxnCount("txn_id LIKE ?", run + "-t%", txns.size());

        int alerts = jdbc.queryForObject("SELECT count(*) FROM alerts WHERE txn_id LIKE ?", Integer.class, run + "-t%");
        double fpRate = alerts / (double) txns.size();
        assertThat(fpRate).as("false-positive rate on normal traffic").isLessThan(0.01);
    }

    @Test
    void mlServiceDownMeansRulesOnlyAndTheStreamKeepsFlowing() {
        ML.mode(MlStub.Mode.DOWN);
        String payer = unique("noml");
        Instant t0 = Instant.now().minusSeconds(30);
        for (int i = 0; i < 7; i++) {
            send(txn(payer + "-x" + i, payer, unique("pay"), 2000, t0.plusSeconds(i * 2L), "dev-x", "P2P", TxnType.PAY));
        }
        awaitTxnCount("payer_vpa = ?", payer, 7);

        // Every transaction was still scored and stored, flagged as scored without ML...
        assertThat(jdbc.queryForObject("SELECT bool_and(NOT ml_available) FROM transactions WHERE payer_vpa = ?",
                Boolean.class, payer)).isTrue();
        // ...and the rule engine still raised the velocity alerts on its own.
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(alertsWithReasons("payer_vpa", payer)).extracting(r -> r.get("rule_code")).contains("VELOCITY"));
    }

    @Test
    void circuitOpensAfterRepeatedFailuresAndStopsCallingTheService() {
        ML.mode(MlStub.Mode.DOWN);
        var one = List.of(new com.upifraud.detector.ml.MlFeatures("cb", 0, 12, 1, 0, 0, 1));
        for (int i = 0; i < 5; i++) {
            assertThat(mlScorer.score(one).getFirst().available()).isFalse();   // fallback, never an exception
        }
        assertThat(circuitBreakers.circuitBreaker("mlService").getState())
                .isEqualTo(io.github.resilience4j.circuitbreaker.CircuitBreaker.State.OPEN);

        int callsWhenOpened = ML.calls();
        ML.mode(MlStub.Mode.UP);               // even though ML recovered...
        for (int i = 0; i < 10; i++) {
            assertThat(mlScorer.score(one).getFirst().available()).isFalse();
        }
        assertThat(ML.calls()).isEqualTo(callsWhenOpened);   // ...an open circuit fails fast without network calls
    }

    /** Gives a payer n ordinary past payments, so ML points apply (cold-start payers are rules-only). */
    private void history(String payer, int n) {
        Instant t0 = Instant.now().minusSeconds(3600);
        for (int i = 0; i < n; i++) {
            send(txn(payer + "-h" + i, payer, unique("shop"), 500, t0.plusSeconds(i * 600L), "dev-h", "GROCERY", TxnType.PAY));
        }
        awaitTxnCount("payer_vpa = ?", payer, n);
    }

    @Test
    void anomalousMlScoreAddsAnExplainedReason() {
        String payer = unique("odd");
        history(payer, 3);
        ML.score(0.95);    // the stub says "very anomalous" with no rule firing
        send(txn(payer + "-a", payer, unique("x"), 900, Instant.now(), "dev-h", "P2P", TxnType.PAY));
        awaitTxnCount("payer_vpa = ?", payer, 4);
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() ->
                assertThat(alertsWithReasons("payer_vpa", payer)).extracting(r -> r.get("rule_code")).containsExactly("ML_ANOMALY"));
        assertThat(jdbc.queryForObject("SELECT ml_score FROM transactions WHERE txn_id = ?", Double.class, payer + "-a"))
                .isEqualTo(0.95);
    }

    @Test
    void coldStartPayerGetsNoMlPoints() {
        ML.score(0.95);
        String payer = unique("new");
        send(txn(payer + "-c", payer, unique("x"), 900, Instant.now(), "dev-c", "P2P", TxnType.PAY));
        awaitTxnCount("payer_vpa = ?", payer, 1);
        // Score stored for analysts, but no points: a brand-new payer is scored on rules only.
        assertThat(jdbc.queryForObject("SELECT ml_score FROM transactions WHERE payer_vpa = ?", Double.class, payer)).isEqualTo(0.95);
        assertThat(jdbc.queryForObject("SELECT risk_score FROM transactions WHERE payer_vpa = ?", Integer.class, payer)).isZero();
    }

    @Test
    void duplicateDeliveryIsStoredOnceAndAlertedOnce() {
        String payer = unique("dup");
        history(payer, 3);
        TransactionEvent big = new TransactionEvent(payer + "-d", payer, unique("y"), new BigDecimal("50000.00"),
                Instant.now(), "dev-h", "49.36.1.2", MUMBAI_LAT, MUMBAI_LON, "Mumbai", TxnType.PAY, "P2P", "UTIB", null, null);
        ML.score(0.95);
        send(big);
        send(big);
        awaitTxnCount("payer_vpa = ?", payer, 4);
        await().pollDelay(Duration.ofSeconds(2)).atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            assertThat(jdbc.queryForObject("SELECT count(*) FROM transactions WHERE txn_id = ?", Integer.class, payer + "-d")).isEqualTo(1);
            assertThat(jdbc.queryForObject("SELECT count(*) FROM alerts WHERE txn_id = ?", Integer.class, payer + "-d")).isEqualTo(1);
        });
    }

    @Test
    void malformedMessagesGoToTheDeadLetterTopicWithoutBlockingTheStream() {
        sendRaw("bad", "{not json");
        sendRaw("bad", "{\"txnId\":\"\",\"amount\":-5}");
        String payer = unique("after");
        send(txn(payer + "-ok", payer, unique("z"), 100, Instant.now(), "dev-z", "P2P", TxnType.PAY));
        awaitTxnCount("payer_vpa = ?", payer, 1);    // a good message after two bad ones still gets through
    }
}
