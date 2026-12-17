package com.upifraud.detector.rules;

import java.util.List;
import java.util.Map;

/**
 * The live configuration of one rule (a row of {@code rule_config}).
 * Params are free-form JSON, so typed getters with defaults keep rule code
 * readable and tolerate a missing or mistyped key without crashing the stream.
 */
public record RuleSettings(String code, boolean enabled, double weight, Map<String, Object> params) {

    public RuleSettings {
        params = params == null ? Map.of() : Map.copyOf(params);
    }

    public int intParam(String name, int defaultValue) {
        return params.get(name) instanceof Number n ? n.intValue() : defaultValue;
    }

    public double doubleParam(String name, double defaultValue) {
        return params.get(name) instanceof Number n ? n.doubleValue() : defaultValue;
    }

    public boolean boolParam(String name, boolean defaultValue) {
        return params.get(name) instanceof Boolean b ? b : defaultValue;
    }

    public String stringParam(String name, String defaultValue) {
        return params.get(name) instanceof String s ? s : defaultValue;
    }

    public List<Double> doubleListParam(String name, List<Double> defaultValue) {
        if (params.get(name) instanceof List<?> list) {
            return list.stream().filter(Number.class::isInstance).map(n -> ((Number) n).doubleValue()).toList();
        }
        return defaultValue;
    }
}
