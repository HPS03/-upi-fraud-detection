package com.upifraud.detector.repository;

import com.upifraud.detector.domain.AnalystActionEntity;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface AnalystActionRepository extends JpaRepository<AnalystActionEntity, Long> {

    @EntityGraph(attributePaths = "user")
    List<AnalystActionEntity> findByAlertIdOrderByCreatedAtDesc(Long alertId);
}
