package com.upifraud.detector.rules;

import com.upifraud.detector.rules.impl.ImpossibleTravelRule;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.Map;

import static com.upifraud.detector.support.TestTxns.NOON_IST;
import static com.upifraud.detector.support.TestTxns.ctx;
import static com.upifraud.detector.support.TestTxns.pay;
import static org.assertj.core.api.Assertions.assertThat;

class ImpossibleTravelRuleTest {

    private static final double MUMBAI_LAT = 19.0760, MUMBAI_LON = 72.8777;
    private static final double DELHI_LAT = 28.6139, DELHI_LON = 77.2090;

    private final ImpossibleTravelRule rule = new ImpossibleTravelRule();
    private final RuleSettings s = RuleTestSupport.settings("IMPOSSIBLE_TRAVEL", 60,
            Map.of("maxSpeedKmh", 500, "minDistanceKm", 50));

    @Test
    void mumbaiToDelhiInFiveMinutesTriggers() {
        var txn = pay().at(NOON_IST).location(DELHI_LAT, DELHI_LON, "Delhi").build();
        var c = ctx().last(MUMBAI_LAT, MUMBAI_LON, NOON_IST.minus(Duration.ofMinutes(5)), "Mumbai").build();
        RuleResult r = rule.evaluate(txn, c, s);
        assertThat(r.triggered()).isTrue();
        assertThat(r.reason()).startsWith("Impossible travel: Mumbai → Delhi, 1,14").contains("in 5 min");
        assertThat((Long) r.details().get("distanceKm")).isBetween(1100L, 1200L);
    }

    @Test
    void mumbaiToDelhiInFourHoursIsAFlightNotFraud() {
        var txn = pay().at(NOON_IST).location(DELHI_LAT, DELHI_LON, "Delhi").build();
        var c = ctx().last(MUMBAI_LAT, MUMBAI_LON, NOON_IST.minus(Duration.ofHours(4)), "Mumbai").build();
        assertThat(rule.evaluate(txn, c, s).triggered()).isFalse();   // ~290 km/h
    }

    @Test
    void gpsJitterBelowMinDistanceIsIgnored() {
        // 10 km in 10 seconds = 3,600 km/h, but it's location noise, not travel.
        var txn = pay().at(NOON_IST).location(MUMBAI_LAT + 0.09, MUMBAI_LON, "Mumbai").build();
        var c = ctx().last(MUMBAI_LAT, MUMBAI_LON, NOON_IST.minusSeconds(10), "Mumbai").build();
        assertThat(rule.evaluate(txn, c, s).triggered()).isFalse();
    }

    @Test
    void noPreviousLocationDoesNotTrigger() {
        assertThat(rule.evaluate(pay().build(), ctx().build(), s).triggered()).isFalse();
        var c = ctx().last(MUMBAI_LAT, MUMBAI_LON, NOON_IST.minusSeconds(60), "Mumbai").build();
        assertThat(rule.evaluate(pay().noLocation().build(), c, s).triggered()).isFalse();
    }

    @Test
    void sameTimestampDoesNotDivideByZero() {
        var txn = pay().at(NOON_IST).location(DELHI_LAT, DELHI_LON, "Delhi").build();
        var c = ctx().last(MUMBAI_LAT, MUMBAI_LON, NOON_IST, "Mumbai").build();
        assertThat(rule.evaluate(txn, c, s).triggered()).isTrue();
    }

    @Test
    void outOfOrderEventsUseAbsoluteTimeGap() {
        var txn = pay().at(NOON_IST).location(DELHI_LAT, DELHI_LON, "Delhi").build();
        var c = ctx().last(MUMBAI_LAT, MUMBAI_LON, NOON_IST.plusSeconds(120), "Mumbai").build();
        assertThat(rule.evaluate(txn, c, s).triggered()).isTrue();
    }
}
