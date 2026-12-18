package com.upifraud.detector.ml;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.ingest.TxnType;
import com.upifraud.detector.support.TestProps;
import com.upifraud.detector.window.DetectionContext;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.TestFactory;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * Guards against training/serving skew: the SAME fixture file is checked by
 * ml-service/tests/test_features.py, so Java (serving) and Python (training)
 * must compute identical features.
 */
class FeatureExtractorParityTest {

    private static final Path FIXTURE = Path.of("../ml-service/tests/fixtures/feature_parity.json");

    private final FeatureExtractor extractor = new FeatureExtractor(TestProps.defaults());

    @TestFactory
    List<DynamicTest> javaMatchesPython() throws Exception {
        JsonNode root = new ObjectMapper().readTree(Files.readString(FIXTURE));
        List<DynamicTest> tests = new ArrayList<>();
        for (JsonNode c : root.get("cases")) {
            tests.add(DynamicTest.dynamicTest(c.get("name").asText(), () -> check(c)));
        }
        return tests;
    }

    private void check(JsonNode c) {
        JsonNode t = c.get("txn");
        JsonNode x = c.get("context");
        TransactionEvent txn = new TransactionEvent("P", "a@x", "b@y", BigDecimal.valueOf(t.get("amount").asDouble()),
                Instant.parse(t.get("timestamp").asText()), "dev", null, t.get("latitude").asDouble(),
                t.get("longitude").asDouble(), null, TxnType.valueOf(t.get("txnType").asText()), "P2P", null, null, null);
        DetectionContext ctx = new DetectionContext(false, 0, x.get("txnCountHistoryWindow").asInt(),
                x.get("prevTxnCount").asLong(), x.get("prevAmountSum").asDouble(), x.get("prevAmountSumSq").asDouble(),
                x.get("lastLatitude").isNull() ? null : x.get("lastLatitude").asDouble(),
                x.get("lastLongitude").isNull() ? null : x.get("lastLongitude").asDouble(),
                x.get("lastLatitude").isNull() ? null : Instant.parse(t.get("timestamp").asText()).minusSeconds(60),
                null, x.get("knownDeviceCount").asInt(), x.get("deviceKnown").asBoolean(),
                x.get("payeeFanInCount").asInt(), 0, 0, false);

        MlFeatures f = extractor.extract(txn, ctx);
        JsonNode e = c.get("expected");
        assertThat(f.amountZscore()).isCloseTo(e.get("amount_zscore").asDouble(), within(1e-3));
        assertThat(f.hourOfDay()).isEqualTo(e.get("hour_of_day").asInt());
        assertThat(f.txnCount10m()).isEqualTo(e.get("txn_count_10m").asInt());
        assertThat(f.isNewDevice()).isEqualTo(e.get("is_new_device").asInt());
        assertThat(f.distanceFromLastKm()).isCloseTo(e.get("distance_from_last_km").asDouble(), within(1e-3));
        assertThat(f.payeeFanin10m()).isEqualTo(e.get("payee_fanin_10m").asInt());
    }
}
