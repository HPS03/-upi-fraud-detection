package com.upifraud.detector.rules.impl;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.rules.FraudRule;
import com.upifraud.detector.rules.RuleResult;
import com.upifraud.detector.rules.RuleSettings;
import com.upifraud.detector.support.Geo;
import com.upifraud.detector.window.DetectionContext;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;

/**
 * Two consecutive payments whose distance / time implies faster-than-airliner
 * travel (default 500 km/h). minDistanceKm ignores GPS and IP-geolocation
 * jitter, where a few km in a few seconds would otherwise look "impossible".
 */
@Component
public class ImpossibleTravelRule implements FraudRule {

    public static final String CODE = "IMPOSSIBLE_TRAVEL";

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public RuleResult evaluate(TransactionEvent txn, DetectionContext ctx, RuleSettings s) {
        if (!txn.isPay() || !txn.hasLocation() || !ctx.hasLastLocation()) {
            return RuleResult.notTriggered(CODE);
        }
        double km = Geo.haversineKm(ctx.lastLatitude(), ctx.lastLongitude(), txn.latitude(), txn.longitude());
        if (km < s.doubleParam("minDistanceKm", 50)) {
            return RuleResult.notTriggered(CODE);
        }
        // abs(): events can arrive slightly out of order; floor at 1 s avoids division by zero.
        long seconds = Math.max(1, Math.abs(Duration.between(ctx.lastTimestamp(), txn.timestamp()).toSeconds()));
        double speedKmh = km / (seconds / 3600.0);
        double maxSpeed = s.doubleParam("maxSpeedKmh", 500);
        if (speedKmh <= maxSpeed) {
            return RuleResult.notTriggered(CODE);
        }
        String from = ctx.lastCity() != null ? ctx.lastCity() : "previous location";
        String to = txn.city() != null ? txn.city() : "current location";
        return RuleResult.triggered(s,
                "Impossible travel: %s → %s, %,.0f km in %s (%,.0f km/h)".formatted(from, to, km, human(seconds), speedKmh),
                Map.of("distanceKm", Math.round(km), "seconds", seconds, "speedKmh", Math.round(speedKmh),
                        "fromCity", from, "toCity", to));
    }

    private static String human(long seconds) {
        return seconds < 120 ? seconds + "s" : (seconds / 60) + " min";
    }
}
