package com.upifraud.detector.rules;

import com.upifraud.detector.rules.impl.MuleFanInRule;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.upifraud.detector.support.TestTxns.ctx;
import static com.upifraud.detector.support.TestTxns.pay;
import static org.assertj.core.api.Assertions.assertThat;

class MuleFanInRuleTest {

    private final MuleFanInRule rule = new MuleFanInRule();
    private final RuleSettings s = RuleTestSupport.settings("MULE_FAN_IN", 55,
            Map.of("maxDistinctPayers", 8, "windowSeconds", 600, "p2pOnly", true));

    @Test
    void triggersWhenP2PPayeeReceivesFromTooManyPayers() {
        RuleResult r = rule.evaluate(pay().payee("mule123@paytm").build(), ctx().fanIn(12).build(), s);
        assertThat(r.triggered()).isTrue();
        assertThat(r.reason()).isEqualTo("Mule fan-in: mule123@paytm received from 12 distinct payers in 10 min");
    }

    @Test
    void boundaryIsStrictlyGreaterThan() {
        assertThat(rule.evaluate(pay().build(), ctx().fanIn(8).build(), s).triggered()).isFalse();
        assertThat(rule.evaluate(pay().build(), ctx().fanIn(9).build(), s).triggered()).isTrue();
    }

    @Test
    void merchantsAreExcludedWhenP2POnly() {
        assertThat(rule.evaluate(pay().category("GROCERY").build(), ctx().fanIn(500).build(), s).triggered()).isFalse();
    }

    @Test
    void merchantsAreIncludedWhenP2POnlyIsOff() {
        RuleSettings all = RuleTestSupport.settings("MULE_FAN_IN", 55, Map.of("maxDistinctPayers", 8, "p2pOnly", false));
        assertThat(rule.evaluate(pay().category("GROCERY").build(), ctx().fanIn(9).build(), all).triggered()).isTrue();
    }

    @Test
    void collectRequestsAreNotFanIn() {
        assertThat(rule.evaluate(pay().collect().build(), ctx().fanIn(50).build(), s).triggered()).isFalse();
    }
}
