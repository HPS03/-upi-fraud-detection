package com.upifraud.detector.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.ExponentialBackOff;

/**
 * Error-handling strategy, by failure type:
 *  * Bad message (unparseable / invalid): sent to the DLT by the pipeline
 *    itself, so it never blocks the partition.
 *  * Infrastructure down (Postgres / Redis): the batch throws, and this
 *    handler retries it with exponential back-off, without limit. Offsets are
 *    not committed, so nothing is lost and nothing is dead-lettered just
 *    because a database was briefly unreachable.
 */
@Configuration
public class KafkaConfig {

    @Bean
    public DefaultErrorHandler kafkaErrorHandler() {
        ExponentialBackOff backOff = new ExponentialBackOff(500, 2.0);
        backOff.setMaxInterval(10_000);
        return new DefaultErrorHandler(backOff);
    }

    /** In compose, topics come from infra/kafka/create-topics.sh; tests and local runs can let the app create them. */
    @Configuration
    @ConditionalOnProperty(name = "detection.topics.create", havingValue = "true")
    static class TopicConfig {

        @Bean
        NewTopic transactionsTopic(DetectionProperties p) {
            return TopicBuilder.name(p.topics().transactions()).partitions(6).replicas(1).build();
        }

        @Bean
        NewTopic alertsTopic(DetectionProperties p) {
            return TopicBuilder.name(p.topics().alerts()).partitions(3).replicas(1).build();
        }

        @Bean
        NewTopic deadLetterTopic(DetectionProperties p) {
            return TopicBuilder.name(p.topics().deadLetter()).partitions(1).replicas(1).build();
        }
    }
}
