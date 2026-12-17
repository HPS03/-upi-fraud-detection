package com.upifraud.detector.repository;

import com.upifraud.detector.domain.AlertEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AlertRepository extends JpaRepository<AlertEntity, Long>, JpaSpecificationExecutor<AlertEntity> {

    /** Fetch-joins the transaction (a to-one, safe with pagination) so the list needs no per-row query for the city. */
    @Override
    @EntityGraph(attributePaths = "transaction")
    Page<AlertEntity> findAll(Specification<AlertEntity> spec, Pageable pageable);
}
