package com.upifraud.detector.repository;

import com.upifraud.detector.domain.AlertReasonEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface AlertReasonRepository extends JpaRepository<AlertReasonEntity, Long> {

    /** One query for the reasons of a whole page of alerts (avoids N+1). */
    List<AlertReasonEntity> findByAlertIdInOrderByWeightDesc(Collection<Long> alertIds);
}
