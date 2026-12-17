package com.upifraud.detector.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * Read-only JPA view of a scored transaction. Rows are WRITTEN by
 * TransactionWriter (JDBC batch, the hot path); @Immutable stops Hibernate
 * from ever issuing an UPDATE for them.
 */
@Entity
@Immutable
@Table(name = "transactions")
public class TransactionEntity {

    @Id
    private Long id;

    @Column(name = "txn_id")
    private String txnId;
    @Column(name = "payer_vpa")
    private String payerVpa;
    @Column(name = "payee_vpa")
    private String payeeVpa;
    private BigDecimal amount;
    @Column(name = "txn_type")
    private String txnType;
    @Column(name = "merchant_category")
    private String merchantCategory;
    @Column(name = "bank_code")
    private String bankCode;
    @Column(name = "device_id")
    private String deviceId;
    @Column(name = "ip_address")
    private String ipAddress;
    private Double latitude;
    private Double longitude;
    private String city;
    @Column(name = "txn_timestamp")
    private Instant txnTimestamp;
    @Column(name = "risk_score")
    private Short riskScore;
    @Column(name = "risk_level")
    private String riskLevel;
    @Column(name = "ml_score")
    private BigDecimal mlScore;
    @Column(name = "ml_available")
    private boolean mlAvailable;
    @JdbcTypeCode(SqlTypes.ARRAY)
    @Column(name = "triggered_rules", columnDefinition = "text[]")
    private String[] triggeredRules;
    @Column(name = "processing_ms")
    private Integer processingMs;
    @Column(name = "simulated_label")
    private String simulatedLabel;
    @Column(name = "created_at")
    private Instant createdAt;

    protected TransactionEntity() {
    }

    public Long getId() { return id; }
    public String getTxnId() { return txnId; }
    public String getPayerVpa() { return payerVpa; }
    public String getPayeeVpa() { return payeeVpa; }
    public BigDecimal getAmount() { return amount; }
    public String getTxnType() { return txnType; }
    public String getMerchantCategory() { return merchantCategory; }
    public String getBankCode() { return bankCode; }
    public String getDeviceId() { return deviceId; }
    public String getIpAddress() { return ipAddress; }
    public Double getLatitude() { return latitude; }
    public Double getLongitude() { return longitude; }
    public String getCity() { return city; }
    public Instant getTxnTimestamp() { return txnTimestamp; }
    public Short getRiskScore() { return riskScore; }
    public String getRiskLevel() { return riskLevel; }
    public BigDecimal getMlScore() { return mlScore; }
    public boolean isMlAvailable() { return mlAvailable; }
    public String[] getTriggeredRules() { return triggeredRules; }
    public Integer getProcessingMs() { return processingMs; }
    public Instant getCreatedAt() { return createdAt; }
    // Deliberately no getter for simulatedLabel: application code has no
    // reason to read ground truth. EvaluationService reads it with SQL.
}
