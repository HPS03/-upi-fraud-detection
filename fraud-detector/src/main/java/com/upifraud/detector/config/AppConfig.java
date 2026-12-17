package com.upifraud.detector.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.time.Clock;

@Configuration
@EnableScheduling
@EnableConfigurationProperties(DetectionProperties.class)
public class AppConfig {

    /** Injected instead of calling Instant.now() directly, so time-dependent code is testable. */
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }
}
