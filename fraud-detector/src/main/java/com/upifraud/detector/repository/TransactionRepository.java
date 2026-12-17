package com.upifraud.detector.repository;

import com.upifraud.detector.domain.TransactionEntity;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface TransactionRepository extends JpaRepository<TransactionEntity, Long> {

    List<TransactionEntity> findByPayerVpaOrderByTxnTimestampDesc(String payerVpa, Pageable pageable);
}
