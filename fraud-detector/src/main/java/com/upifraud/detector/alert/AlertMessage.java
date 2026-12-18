package com.upifraud.detector.alert;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * What subscribers receive on Kafka {@code fraud-alerts} and STOMP
 * {@code /topic/alerts}: enough to render a feed row without another API call.
 */
public record AlertMessage(
        long alertId,
        String txnId,
        String payerVpa,
        String payeeVpa,
        BigDecimal amount,
        String txnType,
        String city,
        int riskScore,
        String riskLevel,
        String status,
        Double mlScore,
        boolean mlAvailable,
        List<Reason> reasons,
        Instant txnTimestamp,
        Instant createdAt,
        Long producedAtMs) {

    public record Reason(String ruleCode, String reason, double weight) {
    }
}
