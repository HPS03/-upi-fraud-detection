package com.upifraud.detector.pipeline;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.upifraud.detector.alert.AlertPublisher;
import com.upifraud.detector.config.DetectionProperties;
import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.metrics.DetectionMetrics;
import com.upifraud.detector.ml.FeatureContribution;
import com.upifraud.detector.ml.FeatureExtractor;
import com.upifraud.detector.ml.MlFeatures;
import com.upifraud.detector.ml.MlResult;
import com.upifraud.detector.ml.MlScorer;
import com.upifraud.detector.persistence.CreatedAlert;
import com.upifraud.detector.persistence.TransactionWriter;
import com.upifraud.detector.rules.RuleConfigService;
import com.upifraud.detector.rules.RuleEngine;
import com.upifraud.detector.rules.RuleResult;
import com.upifraud.detector.rules.RuleSnapshot;
import com.upifraud.detector.scoring.RiskScorer;
import com.upifraud.detector.scoring.ScoreBreakdown;
import com.upifraud.detector.window.DetectionContext;
import com.upifraud.detector.window.WindowStore;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Processes one Kafka batch end to end, MICRO-BATCHED: each expensive hop runs
 * once per batch, not once per transaction.
 *
 *   parse + validate ── bad ──> DLT
 *        │
 *   Redis windows   (1 pipelined round trip: one Lua call per txn)
 *        │
 *   ML score        (1 HTTP call, circuit-breaker protected)
 *        │
 *   rules + score   (pure, in memory)
 *        │
 *   Postgres        (1 JDBC batch in one transaction)
 *        │
 *   publish alerts  (Kafka fraud-alerts + STOMP /topic/alerts, after commit)
 *
 * At low traffic a batch is often 1-10 records, so the latency cost of
 * batching is close to zero; at high traffic it amortises round trips.
 */
@Service
public class DetectionPipeline {

    public static final String ML_ANOMALY = "ML_ANOMALY";
    private static final Logger log = LoggerFactory.getLogger(DetectionPipeline.class);

    private final ObjectMapper mapper;
    private final Validator validator;
    private final RuleConfigService ruleConfig;
    private final WindowStore windows;
    private final FeatureExtractor features;
    private final MlScorer ml;
    private final RuleEngine engine;
    private final RiskScorer scorer;
    private final TransactionWriter writer;
    private final AlertPublisher publisher;
    private final DetectionMetrics metrics;
    private final KafkaTemplate<String, String> kafka;
    private final DetectionProperties props;
    private final Clock clock;

    public DetectionPipeline(ObjectMapper mapper, Validator validator, RuleConfigService ruleConfig, WindowStore windows,
                             FeatureExtractor features, MlScorer ml, RuleEngine engine, RiskScorer scorer,
                             TransactionWriter writer, AlertPublisher publisher, DetectionMetrics metrics,
                             KafkaTemplate<String, String> kafka, DetectionProperties props, Clock clock) {
        this.mapper = mapper;
        this.validator = validator;
        this.ruleConfig = ruleConfig;
        this.windows = windows;
        this.features = features;
        this.ml = ml;
        this.engine = engine;
        this.scorer = scorer;
        this.writer = writer;
        this.publisher = publisher;
        this.metrics = metrics;
        this.kafka = kafka;
        this.props = props;
        this.clock = clock;
    }

    public void process(List<ConsumerRecord<String, String>> records) {
        long start = System.nanoTime();
        List<TransactionEvent> events = new ArrayList<>(records.size());
        Map<String, ConsumerRecord<String, String>> rawByTxn = new HashMap<>();
        for (ConsumerRecord<String, String> rec : records) {
            TransactionEvent e = parse(rec);
            if (e != null) {
                events.add(e);
                rawByTxn.put(e.txnId(), rec);
            }
        }
        if (events.isEmpty()) {
            return;
        }

        RuleSnapshot rules = ruleConfig.snapshot();
        List<DetectionContext> contexts = windows.record(events, rules);
        List<MlFeatures> featureRows = new ArrayList<>(events.size());
        for (int i = 0; i < events.size(); i++) {
            featureRows.add(features.extract(events.get(i), contexts.get(i)));
        }
        List<MlResult> mlResults = ml.score(featureRows);

        List<ScoredTransaction> scored = new ArrayList<>(events.size());
        for (int i = 0; i < events.size(); i++) {
            scored.add(score(events.get(i), contexts.get(i), mlResults.get(i), rules));
        }

        int processingMs = (int) TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        List<CreatedAlert> alerts;
        try {
            alerts = writer.persist(scored, processingMs);
        } catch (DataIntegrityViolationException e) {
            // One bad row fails the whole batch insert. Retry row by row, so
            // only the offending record goes to the DLT and the rest are kept.
            log.warn("Batch insert failed ({}), retrying row by row", e.getMostSpecificCause().getMessage());
            alerts = persistIndividually(scored, processingMs, rawByTxn);
        }
        publisher.publish(alerts);

        long now = clock.millis();
        metrics.batch(records.size(), System.nanoTime() - start);
        for (ScoredTransaction s : scored) {
            metrics.endToEnd(s.event().producedAtMs(), now);
            s.reasons().forEach(r -> metrics.ruleHit(r.ruleCode()));
        }
        for (CreatedAlert a : alerts) {
            metrics.alert(a.scored().score().level().name());
            metrics.alertEndToEnd(a.scored().event().producedAtMs(), now);
        }
    }

    ScoredTransaction score(TransactionEvent event, DetectionContext ctx, MlResult mlResult, RuleSnapshot rules) {
        List<RuleResult> fired = engine.evaluate(event, ctx, rules);
        ScoreBreakdown score = scorer.score(fired, mlResult, event.isPay() ? ctx.prevTxnCount() : Long.MAX_VALUE);
        List<RuleResult> reasons = fired;
        if (score.mlPoints() > 0) {
            // Make the ML contribution explicit, so EVERY alert has at least one human-readable reason.
            reasons = new ArrayList<>(fired);
            reasons.add(new RuleResult(ML_ANOMALY, true, score.mlPoints(), mlReason(mlResult),
                    Map.of("anomalyScore", mlResult.score())));
        }
        return new ScoredTransaction(event, ctx, reasons, mlResult, score);
    }

    private static String mlReason(MlResult r) {
        String top = r.topFeatures().stream().limit(2)
                .map(FeatureContribution::feature).collect(Collectors.joining(", "));
        return "ML anomaly: score %.2f%s".formatted(r.score(), top.isEmpty() ? "" : " (driven by " + top + ")");
    }

    private List<CreatedAlert> persistIndividually(List<ScoredTransaction> scored, int processingMs,
                                                   Map<String, ConsumerRecord<String, String>> rawByTxn) {
        List<CreatedAlert> alerts = new ArrayList<>();
        for (ScoredTransaction s : scored) {
            try {
                alerts.addAll(writer.persist(List.of(s), processingMs));
            } catch (DataIntegrityViolationException e) {
                deadLetter(rawByTxn.get(s.event().txnId()), "db: " + e.getMostSpecificCause().getMessage());
            }
        }
        return alerts;
    }

    private TransactionEvent parse(ConsumerRecord<String, String> rec) {
        if (rec.value() == null || rec.value().isBlank()) {
            deadLetter(rec, "empty message");
            return null;
        }
        TransactionEvent e;
        try {
            e = mapper.readValue(rec.value(), TransactionEvent.class);
        } catch (Exception ex) {
            deadLetter(rec, "unparseable: " + ex.getMessage());
            return null;
        }
        Set<ConstraintViolation<TransactionEvent>> violations = validator.validate(e);
        if (!violations.isEmpty()) {
            deadLetter(rec, "invalid: " + violations.stream()
                    .map(v -> v.getPropertyPath() + " " + v.getMessage()).sorted().collect(Collectors.joining("; ")));
            return null;
        }
        return e;
    }

    /**
     * Synchronous on purpose: if the DLT write fails, the exception fails the
     * batch, offsets are not committed and the message is retried. It is
     * never silently dropped.
     */
    private void deadLetter(ConsumerRecord<String, String> rec, String reason) {
        String why = reason.length() > 500 ? reason.substring(0, 500) : reason;
        log.warn("Dead-lettering record {}-{}@{}: {}", rec.topic(), rec.partition(), rec.offset(), why);
        ProducerRecord<String, String> out = new ProducerRecord<>(props.topics().deadLetter(), rec.key(), rec.value());
        out.headers().add("x-error", why.getBytes(StandardCharsets.UTF_8));
        out.headers().add("x-source", "%s-%d@%d".formatted(rec.topic(), rec.partition(), rec.offset())
                .getBytes(StandardCharsets.UTF_8));
        try {
            kafka.send(out).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException("Could not write to DLT", e);
        }
        metrics.deadLettered();
    }
}
