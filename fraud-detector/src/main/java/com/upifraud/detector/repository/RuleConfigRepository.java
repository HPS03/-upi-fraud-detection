package com.upifraud.detector.repository;

import com.upifraud.detector.domain.RuleConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RuleConfigRepository extends JpaRepository<RuleConfigEntity, String> {
}
