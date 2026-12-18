package com.upifraud.detector.service;

import com.upifraud.detector.domain.AlertEntity;
import com.upifraud.detector.domain.AlertReasonEntity;
import com.upifraud.detector.domain.AlertStatus;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dashboard filters, turned into a JPA Specification (a type-safe WHERE clause
 * built only from the filters that are actually set).
 */
public record AlertFilter(List<String> riskLevels, List<AlertStatus> statuses, String rule, Instant from, Instant to,
                          String vpa) {

    public Specification<AlertEntity> toSpecification() {
        return (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            if (riskLevels != null && !riskLevels.isEmpty()) {
                p.add(root.get("riskLevel").in(riskLevels.stream().map(s -> s.toUpperCase(Locale.ROOT)).toList()));
            }
            if (statuses != null && !statuses.isEmpty()) {
                p.add(root.get("status").in(statuses));
            }
            if (from != null) {
                p.add(cb.greaterThanOrEqualTo(root.get("createdAt"), from));
            }
            if (to != null) {
                p.add(cb.lessThan(root.get("createdAt"), to));
            }
            if (vpa != null && !vpa.isBlank()) {
                // Prefix match: can use the B-tree index (LIKE 'abc%'), unlike '%abc%'.
                String like = vpa.trim().toLowerCase(Locale.ROOT).replace("%", "\\%").replace("_", "\\_") + "%";
                p.add(cb.or(cb.like(cb.lower(root.get("payerVpa")), like, '\\'),
                        cb.like(cb.lower(root.get("payeeVpa")), like, '\\')));
            }
            if (rule != null && !rule.isBlank()) {
                // EXISTS (SELECT 1 FROM alert_reasons r WHERE r.alert_id = a.id AND r.rule_code = ?)
                Subquery<Long> sq = query.subquery(Long.class);
                Root<AlertReasonEntity> r = sq.from(AlertReasonEntity.class);
                sq.select(r.get("alertId")).where(cb.equal(r.get("alertId"), root.get("id")),
                        cb.equal(r.get("ruleCode"), rule.toUpperCase(Locale.ROOT)));
                p.add(cb.exists(sq));
            }
            return cb.and(p.toArray(Predicate[]::new));
        };
    }
}
