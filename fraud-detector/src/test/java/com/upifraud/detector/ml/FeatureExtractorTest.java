package com.upifraud.detector.ml;

import com.upifraud.detector.support.TestProps;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static com.upifraud.detector.support.TestTxns.ctx;
import static com.upifraud.detector.support.TestTxns.pay;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

class FeatureExtractorTest {

    private final FeatureExtractor extractor = new FeatureExtractor(TestProps.defaults());

    @Test
    void zscoreUsesRunningMeanAndStd() {
        // 4 previous payments: 100, 200, 300, 400 -> mean 250, population std ~111.8
        var c = ctx().sums(4, 1000, 100 * 100 + 200 * 200 + 300 * 300 + 400 * 400).build();
        assertThat(FeatureExtractor.amountZscore(500, c)).isCloseTo((500 - 250) / 111.8034, within(1e-3));
    }

    @Test
    void zscoreStdIsFlooredForPerfectlyRegularUsers() {
        // Always exactly Rs 500: std 0, floored at 10% of mean = 50.
        assertThat(FeatureExtractor.amountZscore(600, ctx().history(10, 500).build())).isCloseTo(2.0, within(1e-9));
    }

    @Test
    void zscoreIsZeroWithoutHistoryAndClamped() {
        assertThat(FeatureExtractor.amountZscore(1_000_000, ctx().history(1, 100).build())).isZero();
        assertThat(FeatureExtractor.amountZscore(1_000_000, ctx().history(10, 100).build())).isEqualTo(50.0);
    }

    @Test
    void extractsAllFeatures() {
        var t = pay().id("X").at(Instant.parse("2026-10-20T21:42:00Z")).location(28.6139, 77.2090, "Delhi").build();
        var c = ctx().history10m(4).devices(1, false).fanIn(3)
                .last(19.0760, 72.8777, Instant.parse("2026-10-20T21:30:00Z"), "Mumbai").build();
        MlFeatures f = extractor.extract(t, c);
        assertThat(f.txnId()).isEqualTo("X");
        assertThat(f.hourOfDay()).isEqualTo(3);           // IST
        assertThat(f.txnCount10m()).isEqualTo(4);
        assertThat(f.isNewDevice()).isEqualTo(1);
        assertThat(f.payeeFanin10m()).isEqualTo(3);
        assertThat(f.distanceFromLastKm()).isBetween(1100.0, 1200.0);
    }
}
