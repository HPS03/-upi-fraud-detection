package com.upifraud.detector.rules;

import com.upifraud.detector.rules.impl.OddHourSpikeRule;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Map;

import static com.upifraud.detector.support.TestTxns.ctx;
import static com.upifraud.detector.support.TestTxns.pay;
import static org.assertj.core.api.Assertions.assertThat;

class OddHourSpikeRuleTest {

    // 03:12 IST == 21:42 UTC the previous day
    private static final Instant THREE_AM_IST = Instant.parse("2026-10-20T21:42:00Z");
    private static final Instant FIVE_AM_IST = Instant.parse("2026-10-20T23:30:00Z");

    private final OddHourSpikeRule rule = new OddHourSpikeRule();
    private final RuleSettings s = RuleTestSupport.settings("ODD_HOUR_SPIKE", 30, Map.of(
            "startHour", 1, "endHour", 5, "amountMultiplier", 5, "minAmount", 5000, "minHistory", 5,
            "timezone", "Asia/Kolkata"));

    @Test
    void largeAmountAtThreeAmTriggers() {
        RuleResult r = rule.evaluate(pay().at(THREE_AM_IST).amount(38000).build(), ctx().history(20, 2680).build(), s);
        assertThat(r.triggered()).isTrue();
        assertThat(r.reason()).isEqualTo("Odd hour: ₹38,000 at 03:12 IST, 14.2x avg ₹2,680");
    }

    @Test
    void sameAmountAtNoonDoesNotTrigger() {
        assertThat(rule.evaluate(pay().amount(38000).build(), ctx().history(20, 2680).build(), s).triggered()).isFalse();
    }

    @Test
    void endHourIsExclusive() {
        assertThat(rule.evaluate(pay().at(FIVE_AM_IST).amount(38000).build(), ctx().history(20, 2680).build(), s)
                .triggered()).isFalse();
    }

    @Test
    void normalAmountAtNightDoesNotTrigger() {
        assertThat(rule.evaluate(pay().at(THREE_AM_IST).amount(3000).build(), ctx().history(20, 2680).build(), s)
                .triggered()).isFalse();
    }

    @Test
    void tinyAmountsBelowMinAmountAreIgnoredEvenIfManyTimesAverage() {
        // Rs 4,000 is 40x an average of Rs 100, but below minAmount.
        assertThat(rule.evaluate(pay().at(THREE_AM_IST).amount(4000).build(), ctx().history(20, 100).build(), s)
                .triggered()).isFalse();
    }

    @Test
    void requiresEnoughHistory() {
        assertThat(rule.evaluate(pay().at(THREE_AM_IST).amount(38000).build(), ctx().history(4, 1000).build(), s)
                .triggered()).isFalse();
    }
}
