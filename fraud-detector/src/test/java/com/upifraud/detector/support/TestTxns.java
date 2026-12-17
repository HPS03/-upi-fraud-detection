package com.upifraud.detector.support;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.ingest.TxnType;
import com.upifraud.detector.window.DetectionContext;

import java.math.BigDecimal;
import java.time.Instant;

/** Small builders that keep the tests focused on the one field that matters. */
public final class TestTxns {

    public static final Instant NOON_IST = Instant.parse("2026-10-21T06:30:00Z");

    private TestTxns() {
    }

    public static Builder pay() {
        return new Builder();
    }

    public static Ctx ctx() {
        return new Ctx();
    }

    public static final class Builder {
        private String txnId = "T1";
        private String payer = "alice@okaxis";
        private String payee = "bob@ybl";
        private BigDecimal amount = new BigDecimal("500.00");
        private Instant ts = NOON_IST;
        private String device = "dev-1";
        private Double lat = 19.076;
        private Double lon = 72.8777;
        private String city = "Mumbai";
        private TxnType type = TxnType.PAY;
        private String category = "P2P";
        private Long producedAt = null;

        public Builder id(String v) { txnId = v; return this; }
        public Builder payer(String v) { payer = v; return this; }
        public Builder payee(String v) { payee = v; return this; }
        public Builder amount(double v) { amount = BigDecimal.valueOf(v).setScale(2, java.math.RoundingMode.HALF_UP); return this; }
        public Builder at(Instant v) { ts = v; return this; }
        public Builder device(String v) { device = v; return this; }
        public Builder location(double la, double lo, String c) { lat = la; lon = lo; city = c; return this; }
        public Builder noLocation() { lat = null; lon = null; return this; }
        public Builder collect() { type = TxnType.COLLECT; return this; }
        public Builder category(String v) { category = v; return this; }
        public Builder producedAt(long v) { producedAt = v; return this; }

        public TransactionEvent build() {
            return new TransactionEvent(txnId, payer, payee, amount, ts, device, "49.36.1.2", lat, lon, city, type,
                    category, "UTIB", null, producedAt);
        }
    }

    public static final class Ctx {
        private int velocity = 1;
        private int history = 1;
        private long prevCount = 0;
        private double prevSum = 0;
        private double prevSumSq = 0;
        private Double lastLat;
        private Double lastLon;
        private Instant lastTs;
        private String lastCity;
        private int knownDevices = 0;
        private boolean deviceKnown = false;
        private int fanIn = 1;
        private int collect = 0;
        private int round = 0;
        private boolean roundCandidate = false;

        public Ctx velocity(int v) { velocity = v; return this; }
        public Ctx history10m(int v) { history = v; return this; }
        /** n previous payments of exactly avg (std = 0). */
        public Ctx history(long n, double avg) { prevCount = n; prevSum = n * avg; prevSumSq = n * avg * avg; return this; }
        public Ctx sums(long n, double sum, double sumSq) { prevCount = n; prevSum = sum; prevSumSq = sumSq; return this; }
        public Ctx last(double la, double lo, Instant t, String c) { lastLat = la; lastLon = lo; lastTs = t; lastCity = c; return this; }
        public Ctx devices(int known, boolean thisOneKnown) { knownDevices = known; deviceKnown = thisOneKnown; return this; }
        public Ctx fanIn(int v) { fanIn = v; return this; }
        public Ctx collectTargets(int v) { collect = v; return this; }
        public Ctx round(int count, boolean candidate) { round = count; roundCandidate = candidate; return this; }

        public DetectionContext build() {
            return new DetectionContext(false, velocity, history, prevCount, prevSum, prevSumSq, lastLat, lastLon,
                    lastTs, lastCity, knownDevices, deviceKnown, fanIn, collect, round, roundCandidate);
        }
    }
}
