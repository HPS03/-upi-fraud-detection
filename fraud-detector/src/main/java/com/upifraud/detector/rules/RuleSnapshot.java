package com.upifraud.detector.rules;

import java.util.Map;

/**
 * An immutable view of all rule settings. A whole Kafka batch is scored
 * against ONE snapshot, so an admin edit mid-batch cannot score half the batch
 * with old weights and half with new ones.
 */
public record RuleSnapshot(Map<String, RuleSettings> rules) {

    public RuleSnapshot {
        rules = Map.copyOf(rules);
    }

    /** Settings for a rule; a rule missing from the table counts as disabled. */
    public RuleSettings get(String code) {
        RuleSettings s = rules.get(code);
        return s != null ? s : new RuleSettings(code, false, 0, Map.of());
    }

    public long windowMs(String code, int defaultSeconds) {
        return get(code).intParam("windowSeconds", defaultSeconds) * 1000L;
    }
}
