package com.upifraud.detector.rules;

import com.upifraud.detector.rules.impl.CollectSpamRule;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.upifraud.detector.support.TestTxns.ctx;
import static com.upifraud.detector.support.TestTxns.pay;
import static org.assertj.core.api.Assertions.assertThat;

class CollectSpamRuleTest {

    private final CollectSpamRule rule = new CollectSpamRule();
    private final RuleSettings s = RuleTestSupport.settings("COLLECT_SPAM", 45,
            Map.of("maxDistinctPayees", 10, "windowSeconds", 600));

    @Test
    void triggersOnManyDistinctCollectTargets() {
        RuleResult r = rule.evaluate(pay().collect().payee("refund.help12345@ybl").build(), ctx().collectTargets(15).build(), s);
        assertThat(r.triggered()).isTrue();
        assertThat(r.reason()).isEqualTo("Collect spam: refund.help12345@ybl sent requests to 15 distinct users in 10 min");
    }

    @Test
    void boundary() {
        assertThat(rule.evaluate(pay().collect().build(), ctx().collectTargets(10).build(), s).triggered()).isFalse();
        assertThat(rule.evaluate(pay().collect().build(), ctx().collectTargets(11).build(), s).triggered()).isTrue();
    }

    @Test
    void payTransactionsAreIgnored() {
        assertThat(rule.evaluate(pay().build(), ctx().collectTargets(50).build(), s).triggered()).isFalse();
    }
}
