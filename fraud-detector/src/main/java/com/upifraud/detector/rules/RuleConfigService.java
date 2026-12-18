package com.upifraud.detector.rules;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Caches rule_config in memory. Scoring reads the cache (no DB hit per txn);
 * it is reloaded after an admin edit and every few seconds, so all detector
 * instances converge on an edit made through any one of them.
 */
@Service
public class RuleConfigService {

    private static final Logger log = LoggerFactory.getLogger(RuleConfigService.class);
    private static final TypeReference<Map<String, Object>> MAP = new TypeReference<>() {
    };

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final AtomicReference<RuleSnapshot> current = new AtomicReference<>(new RuleSnapshot(Map.of()));

    public RuleConfigService(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
        refresh();
    }

    public RuleSnapshot snapshot() {
        return current.get();
    }

    @Scheduled(fixedDelayString = "${detection.rule-refresh-ms:15000}")
    public void refresh() {
        try {
            Map<String, RuleSettings> rules = new HashMap<>();
            jdbc.query("SELECT rule_code, enabled, weight, params::text AS params FROM rule_config", rs -> {
                String code = rs.getString("rule_code");
                rules.put(code, new RuleSettings(code, rs.getBoolean("enabled"), rs.getDouble("weight"),
                        parse(rs.getString("params"))));
            });
            current.set(new RuleSnapshot(rules));
        } catch (RuntimeException e) {
            // Keep scoring with the last good config rather than failing.
            log.warn("Could not refresh rule_config, keeping previous snapshot: {}", e.getMessage());
        }
    }

    private Map<String, Object> parse(String json) {
        try {
            return json == null ? Map.of() : mapper.readValue(json, MAP);
        } catch (Exception e) {
            log.warn("Invalid params JSON in rule_config: {}", json);
            return Map.of();
        }
    }
}
