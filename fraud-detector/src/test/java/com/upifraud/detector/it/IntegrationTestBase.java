package com.upifraud.detector.it;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.upifraud.detector.ingest.TransactionEvent;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.kafka.KafkaContainer;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.awaitility.Awaitility.await;

/**
 * Real Kafka, Redis and Postgres in containers, started ONCE for the whole
 * test run (singleton pattern) and shared by every IT class through Spring's
 * test-context cache. Each test uses unique VPAs, so tests don't see each other's state.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
public abstract class IntegrationTestBase {

    @ServiceConnection
    static final PostgreSQLContainer<?> POSTGRES = new PostgreSQLContainer<>("postgres:16-alpine");

    @ServiceConnection
    static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:3.9.1");

    @ServiceConnection(name = "redis")
    static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);

    protected static final MlStub ML = new MlStub();

    static {
        POSTGRES.start();
        KAFKA.start();
        REDIS.start();
    }

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry r) {
        r.add("spring.flyway.locations", () -> "classpath:db/migration,classpath:db/demo");
        r.add("security.jwt.secret", () -> "test-only-key-for-isolated-containers-12345");
        r.add("spring.datasource.password", POSTGRES::getPassword);
        r.add("detection.ml.base-url", ML::url);
        r.add("detection.topics.create", () -> "true");
        r.add("spring.kafka.consumer.auto-offset-reset", () -> "earliest");
    }

    @Autowired
    protected KafkaTemplate<String, String> kafka;

    @Autowired
    protected JdbcTemplate jdbc;

    @Autowired
    protected ObjectMapper mapper;

    @Autowired
    protected CircuitBreakerRegistry circuitBreakers;

    @BeforeEach
    void resetMl() {
        ML.mode(MlStub.Mode.UP);
        ML.score(0.40);
        // A previous test may have tripped the breaker; start each test closed.
        circuitBreakers.circuitBreaker("mlService").reset();
    }

    protected static String unique(String prefix) {
        return prefix + UUID.randomUUID().toString().substring(0, 8) + "@ybl";
    }

    protected void send(TransactionEvent e) {
        try {
            kafka.send("upi-transactions", e.payerVpa(), mapper.writeValueAsString(e)).get();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    protected void sendRaw(String key, String json) {
        try {
            kafka.send("upi-transactions", key, json).get();
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    protected void awaitTxnCount(String sqlWhere, Object arg, int expected) {
        await().atMost(Duration.ofSeconds(30)).pollInterval(Duration.ofMillis(200)).until(() ->
                jdbc.queryForObject("SELECT count(*) FROM transactions WHERE " + sqlWhere, Integer.class, arg) >= expected);
    }

    protected List<Map<String, Object>> alertsWithReasons(String column, String vpa) {
        return jdbc.queryForList("""
                SELECT a.id, a.risk_score, a.risk_level, a.status, r.rule_code, r.reason
                FROM alerts a JOIN alert_reasons r ON r.alert_id = a.id
                WHERE a.%s = ? ORDER BY a.id""".formatted(column), vpa);
    }
}
