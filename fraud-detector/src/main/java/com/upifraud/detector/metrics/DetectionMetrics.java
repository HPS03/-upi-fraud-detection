package com.upifraud.detector.metrics;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Custom Prometheus metrics; names become e.g. fraud_transactions_processed_total. */
@Component
public class DetectionMetrics {

    private final MeterRegistry registry;
    private final Counter processed;
    private final Counter deadLettered;
    private final Timer batchTimer;
    private final Timer endToEnd;
    private final Timer alertEndToEnd;
    private final DistributionSummary batchSize;
    private final Map<String, Counter> alertsByLevel = new ConcurrentHashMap<>();
    private final Map<String, Counter> ruleHits = new ConcurrentHashMap<>();

    public DetectionMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.processed = Counter.builder("fraud.transactions.processed").register(registry);
        this.deadLettered = Counter.builder("fraud.transactions.dead_lettered").register(registry);
        this.batchTimer = Timer.builder("fraud.batch.processing").publishPercentileHistogram().register(registry);
        // Produced (simulator) -> scored and committed. Percentile histograms let Grafana compute p50/p99.
        this.endToEnd = Timer.builder("fraud.e2e.latency")
                .description("Time from the simulator producing a txn to the detector committing its score")
                .publishPercentileHistogram().minimumExpectedValue(Duration.ofMillis(1))
                .maximumExpectedValue(Duration.ofSeconds(30)).register(registry);
        this.alertEndToEnd = Timer.builder("fraud.alert.e2e.latency")
                .description("Time from the simulator producing a txn to its alert being pushed to subscribers")
                .publishPercentileHistogram().minimumExpectedValue(Duration.ofMillis(1))
                .maximumExpectedValue(Duration.ofSeconds(30)).register(registry);
        this.batchSize = DistributionSummary.builder("fraud.batch.size").register(registry);
    }

    public void batch(int size, long nanos) {
        batchSize.record(size);
        batchTimer.record(Duration.ofNanos(nanos));
        processed.increment(size);
    }

    public void endToEnd(Long producedAtMs, long nowMs) {
        if (producedAtMs != null && producedAtMs > 0 && nowMs >= producedAtMs) {
            endToEnd.record(Duration.ofMillis(nowMs - producedAtMs));
        }
    }

    public void alertEndToEnd(Long producedAtMs, long nowMs) {
        if (producedAtMs != null && producedAtMs > 0 && nowMs >= producedAtMs) {
            alertEndToEnd.record(Duration.ofMillis(nowMs - producedAtMs));
        }
    }

    public void alert(String level) {
        // Not "fraud.alerts.created": Prometheus/OpenMetrics reserves the _created
        // suffix, and the counter would be exported as fraud_alerts_total.
        alertsByLevel.computeIfAbsent(level, l -> Counter.builder("fraud.alerts.raised").tag("level", l).register(registry))
                .increment();
    }

    public void ruleHit(String rule) {
        ruleHits.computeIfAbsent(rule, r -> Counter.builder("fraud.rule.triggered").tag("rule", r).register(registry))
                .increment();
    }

    public void deadLettered() {
        deadLettered.increment();
    }
}
