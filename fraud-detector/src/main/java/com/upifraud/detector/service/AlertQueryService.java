package com.upifraud.detector.service;

import com.upifraud.detector.domain.AlertEntity;
import com.upifraud.detector.domain.TransactionEntity;
import com.upifraud.detector.dto.Dtos.ActionDto;
import com.upifraud.detector.dto.Dtos.AlertDetailDto;
import com.upifraud.detector.dto.Dtos.AlertSummaryDto;
import com.upifraud.detector.dto.Dtos.MlDto;
import com.upifraud.detector.dto.Dtos.PageResponse;
import com.upifraud.detector.dto.Dtos.ReasonDto;
import com.upifraud.detector.dto.Dtos.TransactionDto;
import com.upifraud.detector.exception.NotFoundException;
import com.upifraud.detector.repository.AlertReasonRepository;
import com.upifraud.detector.repository.AlertRepository;
import com.upifraud.detector.repository.AnalystActionRepository;
import com.upifraud.detector.repository.TransactionRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class AlertQueryService {

    private static final int TIMELINE_SIZE = 25;

    private final AlertRepository alerts;
    private final AlertReasonRepository reasons;
    private final AnalystActionRepository actions;
    private final TransactionRepository transactions;
    private final JdbcTemplate jdbc;

    public AlertQueryService(AlertRepository alerts, AlertReasonRepository reasons, AnalystActionRepository actions,
                             TransactionRepository transactions, JdbcTemplate jdbc) {
        this.alerts = alerts;
        this.reasons = reasons;
        this.actions = actions;
        this.transactions = transactions;
        this.jdbc = jdbc;
    }

    public PageResponse<AlertSummaryDto> list(AlertFilter filter, Pageable pageable) {
        Page<AlertEntity> page = alerts.findAll(filter.toSpecification(), pageable);
        List<Long> ids = page.getContent().stream().map(AlertEntity::getId).toList();
        Map<Long, List<ReasonDto>> byAlert = ids.isEmpty() ? Map.of() :
                reasons.findByAlertIdInOrderByWeightDesc(ids).stream().collect(Collectors.groupingBy(
                        r -> r.getAlertId(), Collectors.mapping(Mappers::reason, Collectors.toList())));
        List<AlertSummaryDto> content = page.getContent().stream()
                .map(a -> Mappers.summary(a, byAlert.getOrDefault(a.getId(), List.of()))).toList();
        return new PageResponse<>(content, page.getNumber(), page.getSize(), page.getTotalElements(), page.getTotalPages());
    }

    public AlertDetailDto detail(long id) {
        AlertEntity a = alerts.findById(id).orElseThrow(() -> new NotFoundException("Alert " + id + " not found"));
        TransactionEntity t = a.getTransaction();
        List<ReasonDto> rs = reasons.findByAlertIdInOrderByWeightDesc(List.of(id)).stream().map(Mappers::reason).toList();
        List<ActionDto> history = actions.findByAlertIdOrderByCreatedAtDesc(id).stream()
                .map(x -> new ActionDto(x.getId(), x.getAction().name(), x.getPreviousStatus().name(),
                        x.getNewStatus().name(), x.getNote(), x.getUser().getUsername(), x.getCreatedAt()))
                .toList();
        return new AlertDetailDto(
                Mappers.summary(a, rs),
                Mappers.txn(t, a.getId(), a.getStatus().name()),
                new MlDto(t.isMlAvailable(), t.getMlScore(), a.getMlTopFeatures() == null ? List.of() : a.getMlTopFeatures()),
                history,
                payerTimeline(a.getPayerVpa()),
                a.getVersion());
    }

    /** The payer's most recent transactions, with alert status where one exists. */
    List<TransactionDto> payerTimeline(String payerVpa) {
        List<TransactionEntity> recent = transactions.findByPayerVpaOrderByTxnTimestampDesc(payerVpa,
                PageRequest.of(0, TIMELINE_SIZE));
        if (recent.isEmpty()) {
            return List.of();
        }
        Map<Long, Object[]> alertByTxn = new HashMap<>();
        String in = recent.stream().map(x -> "?").collect(Collectors.joining(","));
        jdbc.query("SELECT transaction_id, id, status FROM alerts WHERE transaction_id IN (" + in + ")",
                rs -> {
                    alertByTxn.put(rs.getLong(1), new Object[]{rs.getLong(2), rs.getString(3)});
                }, recent.stream().map(TransactionEntity::getId).toArray());
        return recent.stream().map(x -> {
            Object[] al = alertByTxn.get(x.getId());
            return Mappers.txn(x, al == null ? null : (Long) al[0], al == null ? null : (String) al[1]);
        }).toList();
    }
}
