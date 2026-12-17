package com.upifraud.detector;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * Entry point of the fraud-detector service.
 *
 * Phase 1: boots, runs Flyway migrations and exposes /actuator/health and
 * /actuator/prometheus. Later phases add the Kafka consumer, rule engine,
 * ML client, REST API, WebSocket and security.
 */
@SpringBootApplication
public class FraudDetectorApplication {

    public static void main(String[] args) {
        SpringApplication.run(FraudDetectorApplication.class, args);
    }
}
