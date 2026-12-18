package com.upifraud.detector.alert;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.upifraud.detector.config.DetectionProperties;
import com.upifraud.detector.persistence.CreatedAlert;
import com.upifraud.detector.pipeline.ScoredTransaction;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Fans a new alert out to Kafka (for downstream systems: case management,
 * notifications) and to the dashboard over STOMP.
 *
 * Called only AFTER the DB transaction commits: subscribers never see an
 * alert that a rollback later erases. Publishing is best-effort: Postgres is
 * the source of truth, and the dashboard reloads from the REST API.
 */
@Component
public class AlertPublisher {

    public static final String ALERTS_DESTINATION = "/topic/alerts";
    private static final Logger log = LoggerFactory.getLogger(AlertPublisher.class);

    private final KafkaTemplate<String, String> kafka;
    private final ObjectProvider<SimpMessagingTemplate> stomp;
    private final ObjectMapper mapper;
    private final String topic;

    public AlertPublisher(KafkaTemplate<String, String> kafka, ObjectProvider<SimpMessagingTemplate> stomp,
                          ObjectMapper mapper, DetectionProperties props) {
        this.kafka = kafka;
        this.stomp = stomp;
        this.mapper = mapper;
        this.topic = props.topics().alerts();
    }

    public void publish(List<CreatedAlert> alerts) {
        SimpMessagingTemplate ws = stomp.getIfAvailable();
        for (CreatedAlert a : alerts) {
            AlertMessage msg = toMessage(a);
            try {
                kafka.send(topic, msg.payerVpa(), mapper.writeValueAsString(msg))
                        .whenComplete((r, ex) -> {
                            if (ex != null) {
                                log.warn("Failed to publish alert {} to Kafka: {}", msg.alertId(), ex.toString());
                            }
                        });
            } catch (JsonProcessingException e) {
                log.error("Cannot serialise alert {}", msg.alertId(), e);
            }
            if (ws != null) {
                try {
                    ws.convertAndSend(ALERTS_DESTINATION, msg);
                } catch (RuntimeException e) {
                    log.warn("Failed to push alert {} over WebSocket: {}", msg.alertId(), e.toString());
                }
            }
        }
    }

    static AlertMessage toMessage(CreatedAlert a) {
        ScoredTransaction s = a.scored();
        var e = s.event();
        return new AlertMessage(
                a.alertId(), e.txnId(), e.payerVpa(), e.payeeVpa(), e.amount(), e.txnType().name(), e.city(),
                s.score().riskScore(), s.score().level().name(), "OPEN",
                s.ml().available() ? s.ml().score() : null, s.ml().available(),
                s.reasons().stream().map(r -> new AlertMessage.Reason(r.ruleCode(), r.reason(), r.weight())).toList(),
                e.timestamp(), a.createdAt(), e.producedAtMs());
    }
}
