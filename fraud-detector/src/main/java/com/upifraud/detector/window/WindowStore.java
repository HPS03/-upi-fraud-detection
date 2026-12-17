package com.upifraud.detector.window;

import com.upifraud.detector.config.DetectionProperties;
import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.rules.RuleSettings;
import com.upifraud.detector.rules.RuleSnapshot;
import com.upifraud.detector.rules.impl.CollectSpamRule;
import com.upifraud.detector.rules.impl.MuleFanInRule;
import com.upifraud.detector.rules.impl.RoundAmountPatternRule;
import com.upifraud.detector.rules.impl.VelocityRule;
import org.springframework.core.io.ClassPathResource;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.ReturnType;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Sliding-window state in Redis. For a batch of transactions it runs the
 * {@code record_txn.lua} script once per transaction, all PIPELINED into one
 * network round trip, and returns a {@link DetectionContext} per transaction.
 *
 * Order matters: scripts execute in pipeline order, so within a batch a
 * payer's second payment sees the first one, exactly as if they were sent
 * one by one.
 *
 * Note: the script touches payer AND payee keys, which is fine on a single
 * Redis. On Redis Cluster those keys would hash to different slots, and the
 * script would need splitting into a payer part and a payee part.
 */
@Component
public class WindowStore {

    private static final int KEY_COUNT = 7;

    private final StringRedisTemplate redis;
    private final DetectionProperties props;
    private final byte[] script;
    private volatile String sha;

    public WindowStore(StringRedisTemplate redis, DetectionProperties props) {
        this.redis = redis;
        this.props = props;
        try {
            this.script = StreamUtils.copyToByteArray(new ClassPathResource("redis/record_txn.lua").getInputStream());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public List<DetectionContext> record(List<TransactionEvent> txns, RuleSnapshot rules) {
        if (txns.isEmpty()) {
            return List.of();
        }
        long velocityMs = rules.windowMs(VelocityRule.CODE, 60);
        // The payer txn ZSET must keep at least the longest window read from it.
        long historyMs = Math.max(props.windows().historySeconds() * 1000L, velocityMs);
        long fanInMs = rules.windowMs(MuleFanInRule.CODE, 600);
        long collectMs = rules.windowMs(CollectSpamRule.CODE, 600);
        long roundMs = rules.windowMs(RoundAmountPatternRule.CODE, 3600);
        RuleSettings round = rules.get(RoundAmountPatternRule.CODE);

        List<byte[][]> calls = new ArrayList<>(txns.size());
        List<Boolean> roundFlags = new ArrayList<>(txns.size());
        for (TransactionEvent t : txns) {
            boolean roundCandidate = t.isPay() && RoundAmountPatternRule.isJustUnderLimit(t.amount().doubleValue(), round);
            roundFlags.add(roundCandidate);
            calls.add(args(t, roundCandidate, velocityMs, historyMs, fanInMs, collectMs, roundMs));
        }

        List<Object> replies;
        try {
            replies = runPipeline(calls);
        } catch (RuntimeException e) {
            if (!isNoScript(e)) {
                throw e;
            }
            sha = null;               // Redis restarted and lost its script cache: reload and retry once
            replies = runPipeline(calls);
        }

        List<DetectionContext> out = new ArrayList<>(txns.size());
        for (int i = 0; i < replies.size(); i++) {
            out.add(parse(replies.get(i), roundFlags.get(i)));
        }
        return out;
    }

    private List<Object> runPipeline(List<byte[][]> calls) {
        String scriptSha = loadedSha();
        byte[] shaBytes = scriptSha.getBytes(StandardCharsets.UTF_8);
        return redis.executePipelined((RedisCallback<Object>) connection -> {
            for (byte[][] keysAndArgs : calls) {
                connection.scriptingCommands().evalSha(shaBytes, ReturnType.MULTI, KEY_COUNT, keysAndArgs);
            }
            return null;
        });
    }

    private String loadedSha() {
        String s = sha;
        if (s == null) {
            s = redis.execute((RedisCallback<String>) (RedisConnection c) -> c.scriptingCommands().scriptLoad(script));
            sha = s;
        }
        return s;
    }

    private static boolean isNoScript(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t.getMessage() != null && t.getMessage().contains("NOSCRIPT")) {
                return true;
            }
        }
        return false;
    }

    private byte[][] args(TransactionEvent t, boolean roundCandidate, long velocityMs, long historyMs,
                          long fanInMs, long collectMs, long roundMs) {
        String[] values = {
                // KEYS
                "txn:" + t.payerVpa(),
                "stats:" + t.payerVpa(),
                "devices:" + t.payerVpa(),
                "fanin:" + t.payeeVpa(),
                "collect:" + t.payeeVpa(),
                "round:" + t.payerVpa(),
                "seen:" + t.txnId(),
                // ARGV
                t.txnId(),
                Long.toString(t.timestamp().toEpochMilli()),
                t.amount().toPlainString(),
                nz(t.deviceId()),
                t.latitude() == null ? "" : t.latitude().toString(),
                t.longitude() == null ? "" : t.longitude().toString(),
                nz(t.city()),
                t.txnType().name(),
                t.payerVpa(),
                roundCandidate ? "1" : "0",
                Long.toString(velocityMs),
                Long.toString(historyMs),
                Long.toString(fanInMs),
                Long.toString(collectMs),
                Long.toString(roundMs),
                Long.toString(props.windows().statsTtlDays() * 86_400L),
                Long.toString(props.windows().deviceTtlDays() * 86_400L),
                Long.toString(props.windows().seenTtlSeconds() * 1000L),
        };
        byte[][] bytes = new byte[values.length][];
        for (int i = 0; i < values.length; i++) {
            bytes[i] = values[i].getBytes(StandardCharsets.UTF_8);
        }
        return bytes;
    }

    private static DetectionContext parse(Object reply, boolean roundCandidate) {
        @SuppressWarnings("unchecked")
        List<Object> r = (List<Object>) reply;
        return new DetectionContext(
                "1".equals(str(r, 0)),
                toInt(str(r, 1)),
                toInt(str(r, 2)),
                toLong(str(r, 3)),
                toDouble(str(r, 4)),
                toDouble(str(r, 5)),
                toNullableDouble(str(r, 6)),
                toNullableDouble(str(r, 7)),
                str(r, 8).isEmpty() ? null : Instant.ofEpochMilli(Long.parseLong(str(r, 8))),
                str(r, 9).isEmpty() ? null : str(r, 9),
                toInt(str(r, 10)),
                "1".equals(str(r, 11)),
                toInt(str(r, 12)),
                toInt(str(r, 13)),
                toInt(str(r, 14)),
                roundCandidate);
    }

    private static String str(List<Object> r, int i) {
        Object o = r.get(i);
        if (o == null) {
            return "";
        }
        return o instanceof byte[] b ? new String(b, StandardCharsets.UTF_8) : o.toString();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static int toInt(String s) {
        return s.isEmpty() ? 0 : Integer.parseInt(s);
    }

    private static long toLong(String s) {
        return s.isEmpty() ? 0 : Long.parseLong(s);
    }

    private static double toDouble(String s) {
        return s.isEmpty() ? 0 : Double.parseDouble(s);
    }

    private static Double toNullableDouble(String s) {
        return s.isEmpty() ? null : Double.valueOf(s);
    }
}
