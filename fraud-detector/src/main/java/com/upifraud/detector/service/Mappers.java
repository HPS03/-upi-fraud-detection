package com.upifraud.detector.service;

import com.upifraud.detector.domain.AlertEntity;
import com.upifraud.detector.domain.AlertReasonEntity;
import com.upifraud.detector.domain.TransactionEntity;
import com.upifraud.detector.dto.Dtos.AlertSummaryDto;
import com.upifraud.detector.dto.Dtos.ReasonDto;
import com.upifraud.detector.dto.Dtos.TransactionDto;

import java.util.Arrays;
import java.util.List;

final class Mappers {

    private Mappers() {
    }

    static ReasonDto reason(AlertReasonEntity r) {
        return new ReasonDto(r.getRuleCode(), r.getWeight(), r.getReason(), r.getDetails());
    }

    static AlertSummaryDto summary(AlertEntity a, List<ReasonDto> reasons) {
        TransactionEntity t = a.getTransaction();
        return new AlertSummaryDto(a.getId(), a.getTxnId(), a.getPayerVpa(), a.getPayeeVpa(), a.getAmount(),
                a.getRiskScore(), a.getRiskLevel(), a.getStatus().name(), t.getCity(), t.getTxnType(),
                t.getTxnTimestamp(), a.getCreatedAt(), reasons);
    }

    static TransactionDto txn(TransactionEntity t, Long alertId, String alertStatus) {
        return new TransactionDto(t.getId(), t.getTxnId(), t.getPayerVpa(), t.getPayeeVpa(), t.getAmount(),
                t.getTxnType(), t.getMerchantCategory(), t.getBankCode(), t.getDeviceId(), t.getIpAddress(),
                t.getLatitude(), t.getLongitude(), t.getCity(), t.getTxnTimestamp(), t.getRiskScore(), t.getRiskLevel(),
                t.getMlScore(), t.isMlAvailable(),
                t.getTriggeredRules() == null ? List.of() : Arrays.asList(t.getTriggeredRules()),
                t.getProcessingMs(), alertId, alertStatus);
    }
}
