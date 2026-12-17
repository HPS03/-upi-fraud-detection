package com.upifraud.detector.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.util.Map;

@Entity
@Immutable
@Table(name = "alert_reasons")
public class AlertReasonEntity {

    @Id
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "alert_id")
    private AlertEntity alert;

    @Column(name = "alert_id", insertable = false, updatable = false)
    private Long alertId;

    @Column(name = "rule_code")
    private String ruleCode;
    private BigDecimal weight;
    private String reason;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb")
    private Map<String, Object> details;

    protected AlertReasonEntity() {
    }

    public Long getId() { return id; }
    public Long getAlertId() { return alertId; }
    public String getRuleCode() { return ruleCode; }
    public BigDecimal getWeight() { return weight; }
    public String getReason() { return reason; }
    public Map<String, Object> getDetails() { return details; }
}
