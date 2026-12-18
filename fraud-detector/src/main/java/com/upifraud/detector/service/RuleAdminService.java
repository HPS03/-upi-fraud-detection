package com.upifraud.detector.service;

import com.upifraud.detector.domain.RuleConfigEntity;
import com.upifraud.detector.domain.UserEntity;
import com.upifraud.detector.dto.Dtos.RuleConfigDto;
import com.upifraud.detector.dto.Dtos.RuleUpdate;
import com.upifraud.detector.exception.BadRequestException;
import com.upifraud.detector.exception.NotFoundException;
import com.upifraud.detector.repository.RuleConfigRepository;
import com.upifraud.detector.repository.UserRepository;
import com.upifraud.detector.rules.RuleConfigService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

@Service
public class RuleAdminService {

    private final RuleConfigRepository rules;
    private final UserRepository users;
    private final RuleConfigService cache;
    private final Clock clock;

    public RuleAdminService(RuleConfigRepository rules, UserRepository users, RuleConfigService cache, Clock clock) {
        this.rules = rules;
        this.users = users;
        this.cache = cache;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<RuleConfigDto> list() {
        return rules.findAll().stream().sorted(Comparator.comparing(RuleConfigEntity::getRuleCode)).map(RuleAdminService::toDto).toList();
    }

    /** All-or-nothing update of one or more rules; the scoring cache reloads after commit. */
    @Transactional
    public List<RuleConfigDto> update(List<RuleUpdate> updates, String username) {
        UserEntity admin = users.findByUsername(username).orElseThrow(() -> new NotFoundException("User not found"));
        Instant now = clock.instant();
        for (RuleUpdate u : updates) {
            RuleConfigEntity e = rules.findById(u.ruleCode())
                    .orElseThrow(() -> new NotFoundException("Unknown rule " + u.ruleCode()));
            validateParams(u.ruleCode(), u.params(), e.getParams());
            e.update(u.enabled(), u.weight(), u.params(), admin, now);
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                cache.refresh();
            }
        });
        return list();
    }

    /** Params may be retuned but not reshaped: same keys, and numbers stay non-negative numbers. */
    private static void validateParams(String code, Map<String, Object> next, Map<String, Object> current) {
        for (String key : current.keySet()) {
            if (!next.containsKey(key)) {
                throw new BadRequestException(code + ": missing param '" + key + "'");
            }
            Object was = current.get(key);
            Object now = next.get(key);
            if (was instanceof Number && !(now instanceof Number n && n.doubleValue() >= 0)) {
                throw new BadRequestException(code + ": param '" + key + "' must be a non-negative number");
            }
        }
        for (String key : next.keySet()) {
            if (!current.containsKey(key)) {
                throw new BadRequestException(code + ": unknown param '" + key + "'");
            }
        }
    }

    static RuleConfigDto toDto(RuleConfigEntity e) {
        return new RuleConfigDto(e.getRuleCode(), e.isEnabled(), e.getWeight(), e.getParams(), e.getDescription(),
                e.getUpdatedAt(), e.getUpdatedBy() == null ? null : e.getUpdatedBy().getUsername());
    }
}
