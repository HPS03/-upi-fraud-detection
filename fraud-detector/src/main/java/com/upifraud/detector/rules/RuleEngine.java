package com.upifraud.detector.rules;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.window.DetectionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

/** Runs every enabled rule and returns the ones that fired. */
@Component
public class RuleEngine {

    private static final Logger log = LoggerFactory.getLogger(RuleEngine.class);

    private final List<FraudRule> rules;

    public RuleEngine(List<FraudRule> rules) {
        this.rules = List.copyOf(rules);
    }

    public List<RuleResult> evaluate(TransactionEvent txn, DetectionContext ctx, RuleSnapshot snapshot) {
        List<RuleResult> fired = new ArrayList<>(2);
        for (FraudRule rule : rules) {
            RuleSettings settings = snapshot.get(rule.code());
            if (!settings.enabled()) {
                continue;
            }
            try {
                RuleResult result = rule.evaluate(txn, ctx, settings);
                if (result.triggered()) {
                    fired.add(result);
                }
            } catch (RuntimeException e) {
                // One buggy rule must not stop the others from scoring the transaction.
                log.error("Rule {} failed on txn {}", rule.code(), txn.txnId(), e);
            }
        }
        return fired;
    }

    public List<String> ruleCodes() {
        return rules.stream().map(FraudRule::code).toList();
    }
}
