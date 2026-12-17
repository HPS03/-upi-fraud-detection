package com.upifraud.detector.support;

import com.upifraud.detector.config.DetectionProperties;

import java.time.Duration;

public final class TestProps {

    private TestProps() {
    }

    /** The same values as application.yml. */
    public static DetectionProperties defaults() {
        return new DetectionProperties(40,
                new DetectionProperties.Levels(40, 60, 80),
                new DetectionProperties.Ml(true, "http://x", 40, 0.60, 0.72, 3, Duration.ofMillis(300), Duration.ofMillis(500)),
                new DetectionProperties.Windows(600, 30, 90, 86400),
                new DetectionProperties.Topics("t", "a", "d", false),
                "Asia/Kolkata");
    }
}
