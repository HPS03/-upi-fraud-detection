package com.upifraud.detector.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * A stand-in for the Python ML service, built on the JDK's HttpServer so the
 * tests need no extra container. It can be switched between "up" (returns a
 * fixed score) and "down" (HTTP 503) to exercise the circuit breaker.
 */
public final class MlStub {

    public enum Mode { UP, DOWN }

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final HttpServer server;
    private final AtomicReference<Mode> mode = new AtomicReference<>(Mode.UP);
    private final AtomicReference<Double> score = new AtomicReference<>(0.40);
    private final AtomicInteger calls = new AtomicInteger();

    public MlStub() {
        try {
            server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        server.createContext("/score/batch", exchange -> {
            calls.incrementAndGet();
            byte[] body;
            int status;
            if (mode.get() == Mode.DOWN) {
                status = 503;
                body = "{\"detail\":\"down\"}".getBytes(StandardCharsets.UTF_8);
            } else {
                JsonNode req = MAPPER.readTree(exchange.getRequestBody());
                ObjectNode resp = MAPPER.createObjectNode();
                ArrayNode results = resp.putArray("results");
                for (JsonNode item : req.get("items")) {
                    ObjectNode r = results.addObject();
                    r.put("txn_id", item.get("txn_id").asText());
                    r.put("anomaly_score", score.get());
                    ArrayNode top = r.putArray("top_features");
                    top.addObject().put("feature", "amount_zscore").put("value", item.get("amount_zscore").asDouble())
                            .put("contribution", 0.05);
                }
                resp.put("model_version", "stub");
                status = 200;
                body = MAPPER.writeValueAsBytes(resp);
            }
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        server.start();
    }

    public String url() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void mode(Mode m) {
        mode.set(m);
    }

    public void score(double s) {
        score.set(s);
    }

    public int calls() {
        return calls.get();
    }
}
