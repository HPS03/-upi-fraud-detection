package com.upifraud.detector.rules;

import com.upifraud.detector.rules.impl.RoundAmountPatternRule;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;
import java.util.Map;

import static com.upifraud.detector.support.TestTxns.ctx;
import static com.upifraud.detector.support.TestTxns.pay;
import static org.assertj.core.api.Assertions.assertThat;

class RoundAmountPatternRuleTest {

    private final RoundAmountPatternRule rule = new RoundAmountPatternRule();
    private final RuleSettings s = RuleTestSupport.settings("ROUND_AMOUNT_PATTERN", 30, Map.of(
            "limits", List.of(10000, 50000, 100000), "marginInr", 100, "minRepeats", 3, "windowSeconds", 3600));

    @ParameterizedTest
    @CsvSource({"9999,true", "9900,true", "9899.99,false", "10000,false", "49999,true", "49950,true", "99999,true", "5000,false"})
    void justUnderLimit(double amount, boolean expected) {
        assertThat(RoundAmountPatternRule.isJustUnderLimit(amount, s)).isEqualTo(expected);
    }

    @Test
    void thirdJustUnderLimitPaymentTriggers() {
        RuleResult r = rule.evaluate(pay().amount(9999).build(), ctx().round(3, true).build(), s);
        assertThat(r.triggered()).isTrue();
        assertThat(r.reason()).isEqualTo("Round amounts: 3 just-under-limit payments in 60 min (latest ₹9,999)");
    }

    @Test
    void twoIsNotYetAPattern() {
        assertThat(rule.evaluate(pay().amount(9999).build(), ctx().round(2, true).build(), s).triggered()).isFalse();
    }

    @Test
    void aNormalAmountAfterAPatternDoesNotTrigger() {
        // The window has 3 earlier hits, but THIS payment is ordinary.
        assertThat(rule.evaluate(pay().amount(450).build(), ctx().round(3, false).build(), s).triggered()).isFalse();
    }
}
