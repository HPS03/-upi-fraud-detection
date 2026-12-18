package com.upifraud.detector.ingest;

import com.upifraud.detector.pipeline.DetectionPipeline;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Batch consumer of upi-transactions. Concurrency (one thread per partition,
 * up to 6) is set in application.yml. Offsets are committed after the
 * whole batch is processed (at-least-once). Duplicates are absorbed by the
 * Redis "seen" marker and ON CONFLICT in Postgres.
 */
@Component
public class TransactionBatchListener {

    private final DetectionPipeline pipeline;

    public TransactionBatchListener(DetectionPipeline pipeline) {
        this.pipeline = pipeline;
    }

    @KafkaListener(id = "txn-listener", topics = "${detection.topics.transactions}", batch = "true")
    public void onBatch(List<ConsumerRecord<String, String>> records) {
        pipeline.process(records);
    }
}
