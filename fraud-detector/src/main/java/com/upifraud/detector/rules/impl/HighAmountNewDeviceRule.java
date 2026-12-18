package com.upifraud.detector.rules.impl;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.rules.FraudRule;
import com.upifraud.detector.rules.RuleResult;
import com.upifraud.detector.rules.RuleSettings;
import com.upifraud.detector.support.Money;
import com.upifraud.detector.window.DetectionContext;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Account takeover: the first payment from a device this payer has never used,
 * and the amount is large. Either signal alone is common (people change phones,
 * people pay rent); together they are the classic SIM-swap / OTP-phishing pattern.
 */
@Component
public class HighAmountNewDeviceRule implements FraudRule {

    public static final String CODE = "HIGH_AMOUNT_NEW_DEVICE";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public RuleResult evaluate(TransactionEvent txn, DetectionContext ctx, RuleSettings s) {
        double threshold = s.doubleParam("amountThreshold", 20_000);
        double amount = txn.amount().doubleValue();
        if (!txn.isPay() || !ctx.newDevice() || amount <= threshold) {
            return RuleResult.notTriggered(CODE);
        }
        return RuleResult.triggered(s,
                "New device + " + Money.inr(amount),
                Map.of("deviceId", String.valueOf(txn.deviceId()), "amount", amount,
                        "knownDevices", ctx.knownDeviceCount(), "amountThreshold", threshold));
    }
}
