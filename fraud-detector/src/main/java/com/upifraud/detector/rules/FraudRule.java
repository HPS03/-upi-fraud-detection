package com.upifraud.detector.rules;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.window.DetectionContext;

/**
 * A fraud rule is a PURE function of (transaction, context, settings): no I/O,
 * no clock, no Spring. All state lookups happen beforehand in one Redis call.
 * That makes every rule trivial to unit test and cheap to run at high TPS.
 *
 * To add a rule: implement this interface as a Spring bean and add a row to
 * rule_config. The engine discovers it automatically.
 */
public interface FraudRule {

    String code();

    RuleResult evaluate(TransactionEvent txn, DetectionContext ctx, RuleSettings settings);
}
