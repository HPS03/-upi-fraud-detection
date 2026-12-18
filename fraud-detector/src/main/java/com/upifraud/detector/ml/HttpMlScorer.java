package com.upifraud.detector.ml;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.upifraud.detector.config.DetectionProperties;
import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Calls the ML service for a whole Kafka batch in ONE request (POST /score/batch).
 *
 * Failure handling, in layers:
 *  1. Timeouts: connect 300 ms, read 500 ms. A slow ML service must not stall the stream.
 *  2. Circuit breaker (Resilience4j, "mlService"): after enough failures or slow
 *     calls it OPENS and requests stop going out at all for 10 s, which gives
 *     the service room to recover. It then lets a few trial calls through
 *     (HALF_OPEN) before closing again.
 *  3. Fallback: any failure, including an open circuit, returns "unavailable"
 *     and the transaction is scored on rules only. ml_available=false is
 *     stored, so analysts and the evaluation can see it.
 */
@Component
@ConditionalOnProperty(name = "detection.ml.enabled", havingValue = "true", matchIfMissing = true)
public class HttpMlScorer implements MlScorer {

    private static final Logger log = LoggerFactory.getLogger(HttpMlScorer.class);

    private final RestClient client;
    private final CircuitBreaker breaker;
    private final Counter fallbacks;

    public HttpMlScorer(RestClient.Builder builder, CircuitBreakerRegistry registry,
                        DetectionProperties props, MeterRegistry meters) {
        // HTTP/1.1 explicitly: the JDK client defaults to HTTP/2 and tries an "h2c"
        // upgrade on plain http, which uvicorn mishandles (the POST body is lost).
        HttpClient http = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(props.ml().connectTimeout())
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(props.ml().readTimeout());
        this.client = builder.baseUrl(props.ml().baseUrl()).requestFactory(factory).build();
        this.breaker = registry.circuitBreaker("mlService");
        this.fallbacks = Counter.builder("fraud.ml.fallback").description("Batches scored without ML").register(meters);
    }

    @Override
    public List<MlResult> score(List<MlFeatures> batch) {
        if (batch.isEmpty()) {
            return List.of();
        }
        try {
            return breaker.executeSupplier(() -> call(batch));
        } catch (CallNotPermittedException open) {
            // Circuit is open: fail fast without touching the network.
            return fallback(batch);
        } catch (RuntimeException e) {
            log.warn("ML scoring failed ({}), falling back to rules only", e.toString());
            return fallback(batch);
        }
    }

    public CircuitBreaker.State circuitState() {
        return breaker.getState();
    }

    private List<MlResult> call(List<MlFeatures> batch) {
        BatchResponse response = client.post().uri("/score/batch")
                .body(new BatchRequest(batch))
                .retrieve()
                .body(BatchResponse.class);
        if (response == null || response.results() == null) {
            throw new IllegalStateException("empty ML response");
        }
        Map<String, Item> byId = new HashMap<>();
        response.results().forEach(r -> byId.put(r.txnId(), r));
        List<MlResult> out = new ArrayList<>(batch.size());
        for (MlFeatures f : batch) {
            Item r = byId.get(f.txnId());
            out.add(r == null ? MlResult.unavailable() : new MlResult(true, r.anomalyScore(), r.topFeatures()));
        }
        return out;
    }

    private List<MlResult> fallback(List<MlFeatures> batch) {
        fallbacks.increment();
        return Collections.nCopies(batch.size(), MlResult.unavailable());
    }

    record BatchRequest(List<MlFeatures> items) {
    }

    record BatchResponse(List<Item> results, @JsonProperty("model_version") String modelVersion) {
    }

    record Item(@JsonProperty("txn_id") String txnId,
                @JsonProperty("anomaly_score") Double anomalyScore,
                @JsonProperty("top_features") List<FeatureContribution> topFeatures) {
    }
}
