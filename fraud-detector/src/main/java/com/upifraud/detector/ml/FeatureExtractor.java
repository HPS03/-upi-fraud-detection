package com.upifraud.detector.ml;

import com.upifraud.detector.config.DetectionProperties;
import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.support.Geo;
import com.upifraud.detector.window.DetectionContext;
import org.springframework.stereotype.Component;

import java.time.ZoneId;

/**
 * Turns (transaction, Redis context) into the ML feature vector.
 * Pure function: no I/O. Mirrors ml-service/app/features.py.
 */
@Component
public class FeatureExtractor {

    static final double MAX_ZSCORE = 50;

    private final ZoneId zone;

    public FeatureExtractor(DetectionProperties props) {
        this.zone = ZoneId.of(props.timezone());
    }

    public MlFeatures extract(TransactionEvent t, DetectionContext ctx) {
        // For a COLLECT the device and location belong to the REQUESTER, so
        // comparing them with the payer's history would be meaningless.
        boolean pay = t.isPay();
        return new MlFeatures(
                t.txnId(),
                amountZscore(t.amount().doubleValue(), ctx),
                t.timestamp().atZone(zone).getHour(),
                ctx.txnCountHistoryWindow(),
                pay && ctx.newDevice() ? 1 : 0,
                pay ? distanceKm(t, ctx) : 0,
                ctx.payeeFanInCount());
    }

    /**
     * (amount - mean) / std over the payer's history. The std is floored at
     * 10% of the mean (and Rs 1) so a user who always pays exactly Rs 500
     * does not get an infinite z-score for Rs 501.
     */
    static double amountZscore(double amount, DetectionContext ctx) {
        if (ctx.prevTxnCount() < 2) {
            return 0;
        }
        double mean = ctx.averageAmount();
        double std = Math.max(Math.max(ctx.stdDevAmount(), 0.1 * mean), 1.0);
        double z = (amount - mean) / std;
        return Math.max(-MAX_ZSCORE, Math.min(MAX_ZSCORE, z));
    }

    static double distanceKm(TransactionEvent t, DetectionContext ctx) {
        if (!t.hasLocation() || !ctx.hasLastLocation()) {
            return 0;
        }
        return Geo.haversineKm(ctx.lastLatitude(), ctx.lastLongitude(), t.latitude(), t.longitude());
    }
}
