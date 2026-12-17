package com.upifraud.detector.rules.impl;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.rules.FraudRule;
import com.upifraud.detector.rules.RuleResult;
import com.upifraud.detector.rules.RuleSettings;
import com.upifraud.detector.window.DetectionContext;
import org.springframework.stereotype.Component;

import java.util.Map;

/** More than N payments from one payer within the window (default: > 5 in 60 s). */
@Component
public class VelocityRule implements FraudRule {

    public static final String CODE = "VELOCITY";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public RuleResult evaluate(TransactionEvent txn, DetectionContext ctx, RuleSettings s) {
        int max = s.intParam("maxTxns", 5);
        int window = s.intParam("windowSeconds", 60);
        if (!txn.isPay() || ctx.velocityCount() <= max) {
            return RuleResult.notTriggered(CODE);
        }
        return RuleResult.triggered(s,
                "Velocity: %d txns in %ds".formatted(ctx.velocityCount(), window),
                Map.of("count", ctx.velocityCount(), "maxTxns", max, "windowSeconds", window));
    }
}
