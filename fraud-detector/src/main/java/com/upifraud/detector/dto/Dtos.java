package com.upifraud.detector.dto;

import com.upifraud.detector.domain.ActionType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * API request/response types. Records: immutable, no boilerplate, and they
 * keep JPA entities out of the API, so the DB schema can change without
 * breaking clients (and lazy-loading never leaks into JSON rendering).
 */
public final class Dtos {

    private Dtos() {
    }

    // ---- auth --------------------------------------------------------------
    public record LoginRequest(@NotBlank @Size(max = 50) String username, @NotBlank @Size(max = 100) String password) {
    }

    public record LoginResponse(String token, Instant expiresAt, UserDto user) {
    }

    public record UserDto(String username, String fullName, String role) {
    }

    // ---- alerts ------------------------------------------------------------
    public record ReasonDto(String ruleCode, BigDecimal weight, String reason, Map<String, Object> details) {
    }

    public record AlertSummaryDto(long id, String txnId, String payerVpa, String payeeVpa, BigDecimal amount,
                                  int riskScore, String riskLevel, String status, String city, String txnType,
                                  Instant txnTimestamp, Instant createdAt, List<ReasonDto> reasons) {
    }

    public record TransactionDto(long id, String txnId, String payerVpa, String payeeVpa, BigDecimal amount,
                                 String txnType, String merchantCategory, String bankCode, String deviceId,
                                 String ipAddress, Double latitude, Double longitude, String city,
                                 Instant txnTimestamp, int riskScore, String riskLevel, BigDecimal mlScore,
                                 boolean mlAvailable, List<String> triggeredRules, Integer processingMs,
                                 Long alertId, String alertStatus) {
    }

    public record MlDto(boolean available, BigDecimal score, List<Map<String, Object>> topFeatures) {
    }

    public record ActionDto(long id, String action, String previousStatus, String newStatus, String note,
                            String analyst, Instant createdAt) {
    }

    public record AlertDetailDto(AlertSummaryDto alert, TransactionDto transaction, MlDto ml,
                                 List<ActionDto> actions, List<TransactionDto> payerTimeline, Integer version) {
    }

    public record ActionRequest(@NotNull ActionType action, @Size(max = 1000) String note) {
    }

    /** Broadcast on /topic/alert-updates after an analyst acts. */
    public record AlertStatusMessage(long alertId, String status, String previousStatus, String action,
                                     String analyst, String note, Instant at) {
    }

    public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {
    }

    // ---- stats -------------------------------------------------------------
    public record CountItem(String key, long count) {
    }

    public record PayeeItem(String payeeVpa, long alerts, long distinctPayers, BigDecimal totalAmount) {
    }

    public record CityItem(String city, long alerts, long confirmedFraud) {
    }

    public record TimePoint(Instant minute, long transactions, long alerts) {
    }

    public record OverviewStats(int windowMinutes, double txnsPerSec, double alertsPerMin, long transactions,
                                long alerts, long openAlerts, double mlAvailability, List<CountItem> riskDistribution,
                                List<CountItem> topRules, List<PayeeItem> topSuspiciousPayees,
                                List<CityItem> fraudByCity, List<TimePoint> timeline) {
    }

    // ---- network -----------------------------------------------------------
    public record NetworkNode(String id, String role, long txnCount, BigDecimal totalAmount, int maxRiskScore,
                              boolean flagged) {
    }

    public record NetworkLink(String source, String target, long txnCount, BigDecimal totalAmount, int maxRiskScore,
                              boolean flagged) {
    }

    public record NetworkDto(String center, int windowMinutes, List<NetworkNode> nodes, List<NetworkLink> links) {
    }

    // ---- admin rules -------------------------------------------------------
    public record RuleConfigDto(String ruleCode, boolean enabled, BigDecimal weight, Map<String, Object> params,
                                String description, Instant updatedAt, String updatedBy) {
    }

    public record RuleUpdate(@NotBlank String ruleCode, @NotNull Boolean enabled,
                             @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal weight,
                             @NotNull Map<String, Object> params) {
    }

    public record RuleUpdateRequest(@NotEmpty @Valid List<RuleUpdate> rules) {
    }

    // ---- evaluation --------------------------------------------------------
    public record Confusion(long tp, long fp, long fn, long tn, double precision, double recall, double f1,
                            double falsePositiveRate) {
    }

    public record RuleMetric(String rule, long fired, long firedOnFraud, long scenarioTxns, long scenarioCaught,
                             double precision, double recall, double f1) {
    }

    public record ScenarioMetric(String scenario, long txns, long alerted, double detectionRate) {
    }

    public record AnalystMetric(long markedFraud, long markedSafe, long escalated, long open, double precision) {
    }

    public record EvaluationReport(Integer windowMinutes, long transactions, long labelledFraud, Confusion overall,
                                   List<RuleMetric> perRule, List<ScenarioMetric> perScenario,
                                   AnalystMetric analystLabelled, double mlUnavailableShare, String note) {
    }
}
