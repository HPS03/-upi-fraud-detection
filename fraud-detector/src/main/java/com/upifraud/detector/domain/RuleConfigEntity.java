package com.upifraud.detector.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

@Entity
@Table(name = "rule_config")
public class RuleConfigEntity {

    @Id
    @Column(name = "rule_code")
    private String ruleCode;

    private boolean enabled;

    private BigDecimal weight;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(columnDefinition = "jsonb", nullable = false)
    private Map<String, Object> params;

    private String description;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by")
    private UserEntity updatedBy;

    protected RuleConfigEntity() {
    }

    public void update(boolean enabled, BigDecimal weight, Map<String, Object> params, UserEntity by, Instant at) {
        this.enabled = enabled;
        this.weight = weight;
        this.params = params;
        this.updatedBy = by;
        this.updatedAt = at;
    }

    public String getRuleCode() { return ruleCode; }
    public boolean isEnabled() { return enabled; }
    public BigDecimal getWeight() { return weight; }
    public Map<String, Object> getParams() { return params; }
    public String getDescription() { return description; }
    public Instant getUpdatedAt() { return updatedAt; }
    public UserEntity getUpdatedBy() { return updatedBy; }
}
