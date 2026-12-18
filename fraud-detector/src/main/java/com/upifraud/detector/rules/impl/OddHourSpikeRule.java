package com.upifraud.detector.rules.impl;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.rules.FraudRule;
import com.upifraud.detector.rules.RuleResult;
import com.upifraud.detector.rules.RuleSettings;
import com.upifraud.detector.support.Money;
import com.upifraud.detector.window.DetectionContext;
import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;

/**
 * A large payment in the middle of the night (default 1-5 AM IST), far above
 * the payer's own average. Uses the EVENT time in the user's time zone, not
 * the server clock: the question is "was the user awake?", not "when did we
 * process it?".
 */
@Component
public class OddHourSpikeRule implements FraudRule {

    public static final String CODE = "ODD_HOUR_SPIKE";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public RuleResult evaluate(TransactionEvent txn, DetectionContext ctx, RuleSettings s) {
        if (!txn.isPay() || ctx.prevTxnCount() < s.intParam("minHistory", 5)) {
            return RuleResult.notTriggered(CODE);
        }
        ZonedDateTime local = txn.timestamp().atZone(ZoneId.of(s.stringParam("timezone", "Asia/Kolkata")));
        int hour = local.getHour();
        if (hour < s.intParam("startHour", 1) || hour >= s.intParam("endHour", 5)) {
            return RuleResult.notTriggered(CODE);
        }
        double amount = txn.amount().doubleValue();
        double avg = ctx.averageAmount();
        double multiplier = s.doubleParam("amountMultiplier", 5);
        if (amount < s.doubleParam("minAmount", 5_000) || amount <= multiplier * avg) {
            return RuleResult.notTriggered(CODE);
        }
        double ratio = avg > 0 ? amount / avg : 0;
        return RuleResult.triggered(s,
                "Odd hour: %s at %02d:%02d IST, %.1fx avg %s".formatted(
                        Money.inr(amount), hour, local.getMinute(), ratio, Money.inr(avg)),
                Map.of("hour", hour, "amount", amount, "averageAmount", Math.round(avg), "ratio", Math.round(ratio * 10) / 10.0));
    }
}
