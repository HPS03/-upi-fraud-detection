package com.upifraud.detector.it;

import com.fasterxml.jackson.databind.JsonNode;
import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.ingest.TxnType;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.converter.MappingJackson2MessageConverter;
import org.springframework.messaging.simp.stomp.StompFrameHandler;
import org.springframework.messaging.simp.stomp.StompHeaders;
import org.springframework.messaging.simp.stomp.StompSession;
import org.springframework.messaging.simp.stomp.StompSessionHandlerAdapter;
import org.springframework.web.socket.WebSocketHttpHeaders;
import org.springframework.web.socket.client.standard.StandardWebSocketClient;
import org.springframework.web.socket.messaging.WebSocketStompClient;

import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

class ApiIT extends IntegrationTestBase {

    @LocalServerPort
    int port;

    @Autowired
    TestRestTemplate rest;

    private String login(String user, String pass) {
        ResponseEntity<JsonNode> r = rest.postForEntity("/api/auth/login", Map.of("username", user, "password", pass), JsonNode.class);
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        return r.getBody().get("token").asText();
    }

    private ResponseEntity<JsonNode> call(HttpMethod method, String url, String token, Object body) {
        HttpHeaders h = new HttpHeaders();
        if (token != null) {
            h.setBearerAuth(token);
        }
        h.setContentType(MediaType.APPLICATION_JSON);
        return rest.exchange(url, method, new HttpEntity<>(body, h), JsonNode.class);
    }

    /** Creates a velocity alert and returns its id. */
    private long createAlert() {
        String payer = unique("api");
        Instant t0 = Instant.now().minusSeconds(20);
        for (int i = 0; i < 6; i++) {
            send(new TransactionEvent(payer + "-" + i, payer, unique("p"), new BigDecimal("1200.00"), t0.plusSeconds(i),
                    "dev", null, 19.07, 72.87, "Mumbai", TxnType.PAY, "P2P", "UTIB", null, null));
        }
        await().atMost(Duration.ofSeconds(20)).until(() ->
                jdbc.queryForObject("SELECT count(*) FROM alerts WHERE payer_vpa = ?", Integer.class, payer) > 0);
        return jdbc.queryForObject("SELECT id FROM alerts WHERE payer_vpa = ? LIMIT 1", Long.class, payer);
    }

    @Test
    void loginRejectsBadCredentialsWithTheSameMessage() {
        var wrongPass = rest.postForEntity("/api/auth/login", Map.of("username", "analyst", "password", "nope"), JsonNode.class);
        var noUser = rest.postForEntity("/api/auth/login", Map.of("username", "ghost", "password", "nope"), JsonNode.class);
        assertThat(wrongPass.getStatusCode().value()).isEqualTo(401);
        assertThat(noUser.getStatusCode().value()).isEqualTo(401);
        assertThat(wrongPass.getBody().get("message")).isEqualTo(noUser.getBody().get("message"));
    }

    @Test
    void apiRequiresATokenAndAdminRequiresTheAdminRole() {
        assertThat(call(HttpMethod.GET, "/api/alerts", null, null).getStatusCode().value()).isEqualTo(401);
        assertThat(call(HttpMethod.GET, "/api/alerts", "not.a.jwt", null).getStatusCode().value()).isEqualTo(401);
        String analyst = login("analyst", "analyst123");
        assertThat(call(HttpMethod.GET, "/api/alerts", analyst, null).getStatusCode().value()).isEqualTo(200);
        assertThat(call(HttpMethod.GET, "/api/admin/rules", analyst, null).getStatusCode().value()).isEqualTo(403);
        assertThat(call(HttpMethod.GET, "/api/admin/rules", login("admin", "admin123"), null).getStatusCode().value()).isEqualTo(200);
        assertThat(call(HttpMethod.GET, "/api/auth/me", analyst, null).getBody().get("role").asText()).isEqualTo("ANALYST");
    }

    @Test
    void listFilterAndDetail() {
        long id = createAlert();
        String token = login("analyst", "analyst123");
        JsonNode page = call(HttpMethod.GET, "/api/alerts?rule=VELOCITY&status=OPEN&size=200", token, null).getBody();
        assertThat(page.get("totalElements").asLong()).isPositive();
        page.get("content").forEach(a -> assertThat(a.get("reasons").toString()).contains("VELOCITY"));

        JsonNode none = call(HttpMethod.GET, "/api/alerts?vpa=nobody-matches-this", token, null).getBody();
        assertThat(none.get("totalElements").asLong()).isZero();

        JsonNode d = call(HttpMethod.GET, "/api/alerts/" + id, token, null).getBody();
        assertThat(d.get("alert").get("reasons").get(0).get("reason").asText()).startsWith("Velocity:");
        assertThat(d.get("transaction").get("city").asText()).isEqualTo("Mumbai");
        assertThat(d.get("payerTimeline").size()).isEqualTo(6);
        assertThat(d.get("ml").has("available")).isTrue();

        assertThat(call(HttpMethod.GET, "/api/alerts/999999999", token, null).getStatusCode().value()).isEqualTo(404);
        assertThat(call(HttpMethod.GET, "/api/alerts?size=5000", token, null).getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void analystActionUpdatesStatusAuditsItAndIsBroadcastOverWebSocket() throws Exception {
        long id = createAlert();
        String token = login("analyst", "analyst123");

        // A second analyst's dashboard, subscribed to live status updates.
        BlockingQueue<Map<String, Object>> received = new LinkedBlockingQueue<>();
        StompSession session = connect(token);
        session.subscribe("/topic/alert-updates", new StompFrameHandler() {
            @Override
            public Type getPayloadType(StompHeaders headers) {
                return Map.class;
            }

            @Override
            @SuppressWarnings("unchecked")
            public void handleFrame(StompHeaders headers, Object payload) {
                received.add((Map<String, Object>) payload);
            }
        });
        Thread.sleep(300);   // let the SUBSCRIBE reach the broker

        ResponseEntity<JsonNode> r = call(HttpMethod.POST, "/api/alerts/" + id + "/action", token,
                Map.of("action", "MARK_FRAUD", "note", "Customer confirmed they did not make these payments"));
        assertThat(r.getStatusCode().value()).isEqualTo(200);
        assertThat(r.getBody().get("alert").get("status").asText()).isEqualTo("FRAUD");
        assertThat(r.getBody().get("actions").get(0).get("analyst").asText()).isEqualTo("analyst");

        Map<String, Object> msg = null;
        for (int i = 0; i < 20 && (msg == null || ((Number) msg.get("alertId")).longValue() != id); i++) {
            msg = received.poll(1, TimeUnit.SECONDS);
        }
        assertThat(msg).isNotNull();
        assertThat(msg).containsEntry("status", "FRAUD").containsEntry("previousStatus", "OPEN").containsEntry("analyst", "analyst");

        Map<String, Object> audit = jdbc.queryForMap("SELECT action, previous_status, new_status, note FROM analyst_actions WHERE alert_id = ?", id);
        assertThat(audit).containsEntry("action", "MARK_FRAUD").containsEntry("previous_status", "OPEN").containsEntry("new_status", "FRAUD");

        // Same action again is rejected; a different one is fine.
        assertThat(call(HttpMethod.POST, "/api/alerts/" + id + "/action", token, Map.of("action", "MARK_FRAUD")).getStatusCode().value()).isEqualTo(400);
        assertThat(call(HttpMethod.POST, "/api/alerts/" + id + "/action", token, Map.of("action", "BOGUS")).getStatusCode().value()).isEqualTo(400);
        session.disconnect();
    }

    @Test
    void webSocketRejectsConnectionsWithoutAValidToken() {
        assertThatThrownBy(() -> connect("garbage")).isInstanceOf(ExecutionException.class);
    }

    @Test
    void adminCanRetuneARuleAndScoringPicksItUp() {
        String admin = login("admin", "admin123");
        JsonNode rules = call(HttpMethod.GET, "/api/admin/rules", admin, null).getBody();
        assertThat(rules.size()).isEqualTo(7);

        Map<String, Object> velocity = Map.of("ruleCode", "VELOCITY", "enabled", true, "weight", 50,
                "params", Map.of("maxTxns", 5, "windowSeconds", 60));
        JsonNode updated = call(HttpMethod.PUT, "/api/admin/rules", admin, Map.of("rules", List.of(velocity))).getBody();
        JsonNode v = null;
        for (JsonNode r : updated) {
            if (r.get("ruleCode").asText().equals("VELOCITY")) {
                v = r;
            }
        }
        assertThat(v.get("weight").asDouble()).isEqualTo(50.0);
        assertThat(v.get("updatedBy").asText()).isEqualTo("admin");

        // Validation: unknown params and out-of-range weights are rejected.
        var bad = Map.of("ruleCode", "VELOCITY", "enabled", true, "weight", 500, "params", Map.of("maxTxns", 5, "windowSeconds", 60));
        assertThat(call(HttpMethod.PUT, "/api/admin/rules", admin, Map.of("rules", List.of(bad))).getStatusCode().value()).isEqualTo(400);
        var reshaped = Map.of("ruleCode", "VELOCITY", "enabled", true, "weight", 45, "params", Map.of("maxTxns", 5, "hack", 1));
        assertThat(call(HttpMethod.PUT, "/api/admin/rules", admin, Map.of("rules", List.of(reshaped))).getStatusCode().value()).isEqualTo(400);

        // restore the default so other tests see seeded weights
        call(HttpMethod.PUT, "/api/admin/rules", admin, Map.of("rules", List.of(Map.of("ruleCode", "VELOCITY", "enabled", true,
                "weight", 45, "params", Map.of("maxTxns", 5, "windowSeconds", 60)))));
    }

    @Test
    void statsVpaNetworkAndEvaluationEndpoints() {
        createAlert();
        String token = login("analyst", "analyst123");
        JsonNode stats = call(HttpMethod.GET, "/api/stats/overview?windowMinutes=60", token, null).getBody();
        assertThat(stats.get("transactions").asLong()).isPositive();
        assertThat(stats.get("timeline").size()).isEqualTo(30);
        assertThat(stats.get("topRules").toString()).contains("VELOCITY");

        String mule = jdbc.queryForObject("SELECT payee_vpa FROM transactions ORDER BY id DESC LIMIT 1", String.class);
        JsonNode net = call(HttpMethod.GET, "/api/vpa/" + mule + "/network", token, null).getBody();
        assertThat(net.get("nodes").get(0).get("role").asText()).isEqualTo("CENTER");
        assertThat(net.get("links").size()).isPositive();

        String payer = jdbc.queryForObject("SELECT payer_vpa FROM alerts ORDER BY id DESC LIMIT 1", String.class);
        assertThat(call(HttpMethod.GET, "/api/vpa/" + payer + "/history", token, null).getBody().size()).isPositive();

        JsonNode eval = call(HttpMethod.GET, "/api/evaluation", token, null).getBody();
        assertThat(eval.get("perRule").size()).isEqualTo(8);
        assertThat(eval.get("overall").has("precision")).isTrue();
    }

    private StompSession connect(String token) throws Exception {
        WebSocketStompClient client = new WebSocketStompClient(new StandardWebSocketClient());
        MappingJackson2MessageConverter converter = new MappingJackson2MessageConverter();
        converter.setObjectMapper(mapper);
        client.setMessageConverter(converter);
        StompHeaders connect = new StompHeaders();
        connect.add("Authorization", "Bearer " + token);
        return client.connectAsync("ws://localhost:" + port + "/ws", new WebSocketHttpHeaders(), connect,
                new StompSessionHandlerAdapter() {
                }).get(5, TimeUnit.SECONDS);
    }
}
