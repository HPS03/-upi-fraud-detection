package com.upifraud.detector.rules;

import com.upifraud.detector.rules.impl.VelocityRule;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.upifraud.detector.support.TestTxns.ctx;
import static com.upifraud.detector.support.TestTxns.pay;
import static org.assertj.core.api.Assertions.assertThat;

class VelocityRuleTest {

    private final VelocityRule rule = new VelocityRule();
    private final RuleSettings s = RuleTestSupport.settings("VELOCITY", 45, Map.of("maxTxns", 5, "windowSeconds", 60));

    @Test
    void triggersAboveTheLimit() {
        RuleResult r = rule.evaluate(pay().build(), ctx().velocity(7).build(), s);
        assertThat(r.triggered()).isTrue();
        assertThat(r.weight()).isEqualTo(45);
        assertThat(r.reason()).isEqualTo("Velocity: 7 txns in 60s");
        assertThat(r.details()).containsEntry("count", 7);
    }

    @Test
    void exactlyAtTheLimitDoesNotTrigger() {
        // "> N txns": the 5th payment in a minute is allowed, the 6th is not.
        assertThat(rule.evaluate(pay().build(), ctx().velocity(5).build(), s).triggered()).isFalse();
        assertThat(rule.evaluate(pay().build(), ctx().velocity(6).build(), s).triggered()).isTrue();
    }

    @Test
    void ignoresCollectRequests() {
        assertThat(rule.evaluate(pay().collect().build(), ctx().velocity(20).build(), s).triggered()).isFalse();
    }

    @Test
    void usesConfiguredLimit() {
        RuleSettings strict = RuleTestSupport.settings("VELOCITY", 45, Map.of("maxTxns", 2, "windowSeconds", 30));
        RuleResult r = rule.evaluate(pay().build(), ctx().velocity(3).build(), strict);
        assertThat(r.triggered()).isTrue();
        assertThat(r.reason()).isEqualTo("Velocity: 3 txns in 30s");
    }

    @Test
    void fallsBackToDefaultsWhenParamsMissing() {
        RuleSettings empty = RuleTestSupport.settings("VELOCITY", 45, Map.of());
        assertThat(rule.evaluate(pay().build(), ctx().velocity(6).build(), empty).triggered()).isTrue();
    }
}
