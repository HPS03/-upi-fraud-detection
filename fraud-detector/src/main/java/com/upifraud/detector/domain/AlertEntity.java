package com.upifraud.detector.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** An alert awaiting (or after) analyst triage. Created by TransactionWriter; updated here by analyst actions. */
@Entity
@Table(name = "alerts")
public class AlertEntity {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "transaction_id", updatable = false)
    private TransactionEntity transaction;

    @Column(name = "txn_id", updatable = false)
    private String txnId;
    @Column(name = "payer_vpa", updatable = false)
    private String payerVpa;
    @Column(name = "payee_vpa", updatable = false)
    private String payeeVpa;
    @Column(updatable = false)
    private BigDecimal amount;
    @Column(name = "risk_score", updatable = false)
    private Short riskScore;
    @Column(name = "risk_level", updatable = false)
    private String riskLevel;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "ml_top_features", columnDefinition = "jsonb", updatable = false)
    private List<Map<String, Object>> mlTopFeatures;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AlertStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "assigned_to")
    private UserEntity assignedTo;

    @Column(name = "resolved_at")
    private Instant resolvedAt;

    /** Optimistic lock: a concurrent update by another analyst fails instead of being overwritten. */
    @Version
    private Integer version;

    @Column(name = "created_at", updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @OneToMany(mappedBy = "alert", fetch = FetchType.LAZY)
    @OrderBy("weight DESC")
    private List<AlertReasonEntity> reasons = new ArrayList<>();

    protected AlertEntity() {
    }

    /** Applies an analyst decision. Returns the previous status for the audit trail. */
    public AlertStatus applyAction(ActionType action, UserEntity analyst, Instant at) {
        AlertStatus previous = status;
        status = action.resultingStatus();
        assignedTo = analyst;
        updatedAt = at;
        resolvedAt = (status == AlertStatus.FRAUD || status == AlertStatus.SAFE) ? at : null;
        return previous;
    }

    public Long getId() { return id; }
    public TransactionEntity getTransaction() { return transaction; }
    public String getTxnId() { return txnId; }
    public String getPayerVpa() { return payerVpa; }
    public String getPayeeVpa() { return payeeVpa; }
    public BigDecimal getAmount() { return amount; }
    public Short getRiskScore() { return riskScore; }
    public String getRiskLevel() { return riskLevel; }
    public List<Map<String, Object>> getMlTopFeatures() { return mlTopFeatures; }
    public AlertStatus getStatus() { return status; }
    public UserEntity getAssignedTo() { return assignedTo; }
    public Instant getResolvedAt() { return resolvedAt; }
    public Integer getVersion() { return version; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public List<AlertReasonEntity> getReasons() { return reasons; }
}
