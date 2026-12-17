package com.upifraud.detector.rules.impl;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.rules.FraudRule;
import com.upifraud.detector.rules.RuleResult;
import com.upifraud.detector.rules.RuleSettings;
import com.upifraud.detector.window.DetectionContext;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * One VPA sending COLLECT (payment request) messages to many distinct users:
 * the "approve to receive your refund" scam. For a COLLECT the requester is
 * the PAYEE, so the window is keyed by payeeVpa.
 */
@Component
public class CollectSpamRule implements FraudRule {

    public static final String CODE = "COLLECT_SPAM";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public RuleResult evaluate(TransactionEvent txn, DetectionContext ctx, RuleSettings s) {
        int max = s.intParam("maxDistinctPayees", 10);
        if (!txn.isCollect() || ctx.collectTargetCount() <= max) {
            return RuleResult.notTriggered(CODE);
        }
        int windowMin = s.intParam("windowSeconds", 600) / 60;
        return RuleResult.triggered(s,
                "Collect spam: %s sent requests to %d distinct users in %d min".formatted(
                        txn.payeeVpa(), ctx.collectTargetCount(), windowMin),
                Map.of("requesterVpa", txn.payeeVpa(), "distinctTargets", ctx.collectTargetCount(), "maxDistinctPayees", max));
    }
}
