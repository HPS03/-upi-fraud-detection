package com.upifraud.detector.rules;

import java.util.Map;

public final class RuleTestSupport {

    private RuleTestSupport() {
    }

    public static RuleSettings settings(String code, double weight, Map<String, Object> params) {
        return new RuleSettings(code, true, weight, params);
    }
}
