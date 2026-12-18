package com.upifraud.detector.rules;

import com.upifraud.detector.rules.impl.HighAmountNewDeviceRule;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static com.upifraud.detector.support.TestTxns.ctx;
import static com.upifraud.detector.support.TestTxns.pay;
import static org.assertj.core.api.Assertions.assertThat;

class HighAmountNewDeviceRuleTest {

    private final HighAmountNewDeviceRule rule = new HighAmountNewDeviceRule();
    private final RuleSettings s = RuleTestSupport.settings("HIGH_AMOUNT_NEW_DEVICE", 50, Map.of("amountThreshold", 20000));

    @Test
    void triggersOnNewDeviceWithLargeAmount() {
        RuleResult r = rule.evaluate(pay().amount(45000).device("dev-new").build(), ctx().devices(1, false).build(), s);
        assertThat(r.triggered()).isTrue();
        assertThat(r.reason()).isEqualTo("New device + ₹45,000");
    }

    @Test
    void knownDeviceDoesNotTrigger() {
        assertThat(rule.evaluate(pay().amount(45000).build(), ctx().devices(1, true).build(), s).triggered()).isFalse();
    }

    @Test
    void smallAmountOnNewDeviceDoesNotTrigger() {
        assertThat(rule.evaluate(pay().amount(19999).build(), ctx().devices(1, false).build(), s).triggered()).isFalse();
        assertThat(rule.evaluate(pay().amount(20000).build(), ctx().devices(1, false).build(), s).triggered()).isFalse();
    }

    @Test
    void brandNewPayerHasNoNewDeviceYet() {
        // No device history at all: we cannot call it a takeover.
        assertThat(rule.evaluate(pay().amount(90000).build(), ctx().devices(0, false).build(), s).triggered()).isFalse();
    }

    @Test
    void formatsLakhsTheIndianWay() {
        RuleResult r = rule.evaluate(pay().amount(150000).build(), ctx().devices(2, false).build(), s);
        assertThat(r.reason()).isEqualTo("New device + ₹1,50,000");
    }
}
