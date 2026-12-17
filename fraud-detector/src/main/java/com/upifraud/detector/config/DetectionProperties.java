package com.upifraud.detector.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

/**
 * Typed view of the {@code detection.*} block in application.yml.
 * Rule weights/params live in the rule_config table (editable at runtime);
 * this holds the scoring thresholds and infrastructure knobs.
 */
@Validated
@ConfigurationProperties("detection")
public record DetectionProperties(
        @DefaultValue("40") @Min(1) @Max(100) int alertThreshold,
        @DefaultValue Levels levels,
        @DefaultValue Ml ml,
        @DefaultValue Windows windows,
        @DefaultValue Topics topics,
        @DefaultValue("Asia/Kolkata") String timezone) {

    /** Lower bounds of each risk level; below {@code medium} is LOW. */
    public record Levels(@DefaultValue("40") int medium, @DefaultValue("60") int high, @DefaultValue("80") int critical) {
    }

    /**
     * ML blend: mlPoints = maxPoints * clamp((score - scoreFloor) / (scoreCeiling - scoreFloor), 0, 1).
     * Normal traffic sits below the floor and contributes nothing.
     * minHistory: payers with fewer previous payments get no ML points (cold start, see RiskScorer).
     */
    public record Ml(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("http://localhost:8000") String baseUrl,
            @DefaultValue("40") double maxPoints,
            @DefaultValue("0.60") double scoreFloor,
            @DefaultValue("0.72") double scoreCeiling,
            @DefaultValue("3") int minHistory,
            @DefaultValue("300ms") Duration connectTimeout,
            @DefaultValue("500ms") Duration readTimeout) {
    }

    public record Windows(
            @DefaultValue("600") int historySeconds,
            @DefaultValue("30") int statsTtlDays,
            @DefaultValue("90") int deviceTtlDays,
            @DefaultValue("86400") int seenTtlSeconds) {
    }

    public record Topics(
            @DefaultValue("upi-transactions") String transactions,
            @DefaultValue("fraud-alerts") String alerts,
            @DefaultValue("upi-transactions.DLT") String deadLetter,
            @DefaultValue("false") boolean create) {
    }
}
