package com.upifraud.detector.security;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;
import java.util.List;

@Validated
@ConfigurationProperties("security")
public record SecurityProperties(@jakarta.validation.Valid @DefaultValue Jwt jwt, @DefaultValue("http://localhost:5173,http://localhost:3000") List<String> allowedOrigins) {

    /** HS256 needs a key of at least 256 bits (32 bytes); startup fails fast otherwise. */
    public record Jwt(@NotBlank @Size(min = 32) String secret,
                      @DefaultValue("8h") Duration ttl,
                      @DefaultValue("upi-fraud-detector") String issuer) {
    }
}
