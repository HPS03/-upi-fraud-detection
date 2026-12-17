package com.upifraud.detector.rules.impl;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.rules.FraudRule;
import com.upifraud.detector.rules.RuleResult;
import com.upifraud.detector.rules.RuleSettings;
import com.upifraud.detector.support.Money;
import com.upifraud.detector.window.DetectionContext;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Structuring: repeated amounts just under a common limit (₹9,999, ₹49,999)
 * to stay below review thresholds. One such amount is ordinary; three in an
 * hour is a pattern.
 */
@Component
public class RoundAmountPatternRule implements FraudRule {

    public static final String CODE = "ROUND_AMOUNT_PATTERN";
    private static final List<Double> DEFAULT_LIMITS = List.of(10_000d, 50_000d, 100_000d);

    @Override
    public String code() {
        return CODE;
    }

    /** True when limit - margin <= amount < limit for any configured limit. Also used to build the Redis window. */
    public static boolean isJustUnderLimit(double amount, RuleSettings s) {
        double margin = s.doubleParam("marginInr", 100);
        for (double limit : s.doubleListParam("limits", DEFAULT_LIMITS)) {
            if (amount >= limit - margin && amount < limit) {
                return true;
            }
        }
        return false;
    }

    @Override
    public RuleResult evaluate(TransactionEvent txn, DetectionContext ctx, RuleSettings s) {
        int minRepeats = s.intParam("minRepeats", 3);
        if (!txn.isPay() || !ctx.roundCandidate() || ctx.roundAmountCount() < minRepeats) {
            return RuleResult.notTriggered(CODE);
        }
        int windowMin = s.intParam("windowSeconds", 3600) / 60;
        return RuleResult.triggered(s,
                "Round amounts: %d just-under-limit payments in %d min (latest %s)".formatted(
                        ctx.roundAmountCount(), windowMin, Money.inr(txn.amount())),
                Map.of("count", ctx.roundAmountCount(), "amount", txn.amount().doubleValue(), "minRepeats", minRepeats));
    }
}
