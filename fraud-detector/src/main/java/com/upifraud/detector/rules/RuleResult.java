package com.upifraud.detector.rules;

import java.util.Map;

/**
 * Outcome of one rule for one transaction. {@code reason} is the human-readable
 * explanation shown to analysts; {@code details} is the machine-readable
 * evidence stored as JSONB.
 */
public record RuleResult(String ruleCode, boolean triggered, double weight, String reason, Map<String, Object> details) {

    public static RuleResult notTriggered(String ruleCode) {
        return new RuleResult(ruleCode, false, 0, null, Map.of());
    }

    public static RuleResult triggered(RuleSettings settings, String reason, Map<String, Object> details) {
        return new RuleResult(settings.code(), true, settings.weight(), reason, details);
    }
}
