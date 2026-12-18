package com.upifraud.detector.it;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.ingest.TxnType;
import com.upifraud.detector.rules.RuleConfigService;
import com.upifraud.detector.window.DetectionContext;
import com.upifraud.detector.window.WindowStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The Lua script against a real Redis. */
class WindowStoreIT extends IntegrationTestBase {

    @Autowired
    WindowStore store;

    @Autowired
    RuleConfigService rules;

    private static TransactionEvent t(String id, String payer, String payee, double amount, Instant ts, String device,
                                      double lat, TxnType type) {
        return new TransactionEvent(id, payer, payee, BigDecimal.valueOf(amount), ts, device, null, lat, 72.0, "City" + lat,
                type, "P2P", null, null, null);
    }

    @Test
    void countsWindowsAndHistoryInOrderWithinOneBatch() {
        String payer = unique("w");
        Instant t0 = Instant.parse("2026-10-21T06:00:00Z");
        List<TransactionEvent> batch = new ArrayList<>();
        batch.add(t(payer + "1", payer, "a@x", 100, t0, "d1", 19.0, TxnType.PAY));
        batch.add(t(payer + "2", payer, "b@x", 300, t0.plusSeconds(10), "d1", 19.1, TxnType.PAY));
        batch.add(t(payer + "3", payer, "c@x", 9999, t0.plusSeconds(20), "d2", 28.6, TxnType.PAY));
        batch.add(t(payer + "4", payer, "d@x", 50, t0.plusSeconds(90), "d1", 28.6, TxnType.PAY));   // 90 s: first two out of the 60 s window

        List<DetectionContext> c = store.record(batch, rules.snapshot());

        assertThat(c.get(0).velocityCount()).isEqualTo(1);
        assertThat(c.get(0).prevTxnCount()).isZero();
        assertThat(c.get(0).knownDeviceCount()).isZero();          // brand-new payer

        assertThat(c.get(1).velocityCount()).isEqualTo(2);
        assertThat(c.get(1).averageAmount()).isEqualTo(100);
        assertThat(c.get(1).lastLatitude()).isEqualTo(19.0);
        assertThat(c.get(1).deviceKnown()).isTrue();

        assertThat(c.get(2).newDevice()).isTrue();                  // d2 never seen before
        assertThat(c.get(2).roundCandidate()).isTrue();
        assertThat(c.get(2).roundAmountCount()).isEqualTo(1);
        assertThat(c.get(2).averageAmount()).isEqualTo(200);

        assertThat(c.get(3).velocityCount()).isEqualTo(1);          // [30 s, 90 s]: only #4 itself
        assertThat(c.get(3).txnCountHistoryWindow()).isEqualTo(4);  // all four within 10 min
        assertThat(c.get(3).deviceKnown()).isTrue();
    }

    @Test
    void outOfOrderEventOnlySeesItsOwnWindow() {
        String payer = unique("ooo");
        Instant now = Instant.parse("2026-10-21T12:00:00Z");
        List<TransactionEvent> batch = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            batch.add(t(payer + i, payer, "a@x", 100, now.plusSeconds(i), "d1", 19.0, TxnType.PAY));
        }
        // An event stamped 9 hours earlier (e.g. the 3 AM odd-hour case) arrives after them.
        batch.add(t(payer + "late", payer, "b@x", 100, now.minusSeconds(9 * 3600), "d1", 19.0, TxnType.PAY));
        List<DetectionContext> c = store.record(batch, rules.snapshot());
        assertThat(c.get(5).velocityCount()).isEqualTo(6);
        assertThat(c.getLast().velocityCount()).isEqualTo(1);   // not the 6 later payments
    }

    @Test
    void fanInCountsDistinctPayersNotPayments() {
        String payee = unique("payee");
        Instant t0 = Instant.parse("2026-10-21T06:00:00Z");
        List<TransactionEvent> batch = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            String payer = "same-or-not-" + (i % 3) + payee;    // only 3 distinct payers
            batch.add(t(payee + i, payer, payee, 100, t0.plusSeconds(i), "d", 19.0, TxnType.PAY));
        }
        List<DetectionContext> c = store.record(batch, rules.snapshot());
        assertThat(c.getLast().payeeFanInCount()).isEqualTo(3);
    }

    @Test
    void collectRequestsOnlyFeedTheCollectWindow() {
        String requester = unique("req");
        String target = unique("tgt");
        Instant t0 = Instant.parse("2026-10-21T06:00:00Z");
        List<DetectionContext> c = store.record(List.of(
                t(requester + "c1", target, requester, 999, t0, "dx", 19.0, TxnType.COLLECT),
                t(requester + "c2", unique("tgt2"), requester, 999, t0.plusSeconds(1), "dx", 19.0, TxnType.COLLECT),
                t(requester + "p1", target, "shop@x", 100, t0.plusSeconds(2), "d-own", 19.0, TxnType.PAY)),
                rules.snapshot());
        assertThat(c.get(1).collectTargetCount()).isEqualTo(2);
        // The COLLECTs did not touch the target's payer history or devices.
        assertThat(c.get(2).prevTxnCount()).isZero();
        assertThat(c.get(2).knownDeviceCount()).isZero();
    }

    @Test
    void redeliveredTransactionIsNotCountedTwice() {
        String payer = unique("idem");
        TransactionEvent e = t(payer + "1", payer, "a@x", 100, Instant.parse("2026-10-21T06:00:00Z"), "d1", 19.0, TxnType.PAY);
        DetectionContext first = store.record(List.of(e), rules.snapshot()).getFirst();
        DetectionContext again = store.record(List.of(e), rules.snapshot()).getFirst();
        assertThat(first.duplicate()).isFalse();
        assertThat(again.duplicate()).isTrue();
        assertThat(again.velocityCount()).isEqualTo(1);
        assertThat(again.prevTxnCount()).isEqualTo(1);   // history already includes it, once
    }
}
