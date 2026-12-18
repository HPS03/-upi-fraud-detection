package com.upifraud.detector.rules;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.rules.impl.VelocityRule;
import com.upifraud.detector.window.DetectionContext;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.upifraud.detector.support.TestTxns.ctx;
import static com.upifraud.detector.support.TestTxns.pay;
import static org.assertj.core.api.Assertions.assertThat;

class RuleEngineTest {

    private final FraudRule exploding = new FraudRule() {
        public String code() { return "BROKEN"; }
        public RuleResult evaluate(TransactionEvent t, DetectionContext c, RuleSettings s) { throw new IllegalStateException("bug"); }
    };

    @Test
    void disabledRulesAreSkipped() {
        RuleEngine engine = new RuleEngine(List.of(new VelocityRule()));
        RuleSnapshot off = new RuleSnapshot(Map.of("VELOCITY", new RuleSettings("VELOCITY", false, 45, Map.of())));
        assertThat(engine.evaluate(pay().build(), ctx().velocity(50).build(), off)).isEmpty();
    }

    @Test
    void ruleMissingFromConfigCountsAsDisabled() {
        RuleEngine engine = new RuleEngine(List.of(new VelocityRule()));
        assertThat(engine.evaluate(pay().build(), ctx().velocity(50).build(), new RuleSnapshot(Map.of()))).isEmpty();
    }

    @Test
    void aFailingRuleDoesNotStopTheOthers() {
        RuleEngine engine = new RuleEngine(List.of(exploding, new VelocityRule()));
        RuleSnapshot on = new RuleSnapshot(Map.of(
                "VELOCITY", new RuleSettings("VELOCITY", true, 45, Map.of()),
                "BROKEN", new RuleSettings("BROKEN", true, 10, Map.of())));
        assertThat(engine.evaluate(pay().build(), ctx().velocity(9).build(), on))
                .extracting(RuleResult::ruleCode).containsExactly("VELOCITY");
    }
}
