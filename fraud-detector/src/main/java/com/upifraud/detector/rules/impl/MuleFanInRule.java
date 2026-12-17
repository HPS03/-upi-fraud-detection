package com.upifraud.detector.rules.impl;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.rules.FraudRule;
import com.upifraud.detector.rules.RuleResult;
import com.upifraud.detector.rules.RuleSettings;
import com.upifraud.detector.window.DetectionContext;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Money-mule detection: a personal account suddenly receives from many
 * DISTINCT payers in a short window. Merchants are excluded by default
 * (p2pOnly), because a grocery store receiving from 500 people is normal.
 */
@Component
public class MuleFanInRule implements FraudRule {

    public static final String CODE = "MULE_FAN_IN";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public RuleResult evaluate(TransactionEvent txn, DetectionContext ctx, RuleSettings s) {
        int max = s.intParam("maxDistinctPayers", 8);
        int windowMin = s.intParam("windowSeconds", 600) / 60;
        if (!txn.isPay() || (s.boolParam("p2pOnly", true) && !txn.isP2P()) || ctx.payeeFanInCount() <= max) {
            return RuleResult.notTriggered(CODE);
        }
        return RuleResult.triggered(s,
                "Mule fan-in: %s received from %d distinct payers in %d min".formatted(
                        txn.payeeVpa(), ctx.payeeFanInCount(), windowMin),
                Map.of("payeeVpa", txn.payeeVpa(), "distinctPayers", ctx.payeeFanInCount(), "maxDistinctPayers", max));
    }
}
