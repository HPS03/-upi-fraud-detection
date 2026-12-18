package com.upifraud.detector.scoring;

import com.upifraud.detector.ml.MlResult;
import com.upifraud.detector.rules.RuleResult;
import com.upifraud.detector.support.TestProps;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class RiskScorerTest {

    private final RiskScorer scorer = new RiskScorer(TestProps.defaults());

    private static RuleResult rule(double w) {
        return new RuleResult("R", true, w, "r", Map.of());
    }

    private static MlResult ml(double s) {
        return new MlResult(true, s, List.of());
    }

    @Test
    void noRulesAndNormalMlIsLow() {
        ScoreBreakdown b = scorer.score(List.of(), ml(0.45));
        assertThat(b.riskScore()).isZero();
        assertThat(b.level()).isEqualTo(RiskLevel.LOW);
        assertThat(b.alert()).isFalse();
    }

    @Test
    void strongRuleAlertsOnItsOwn() {
        ScoreBreakdown b = scorer.score(List.of(rule(60)), ml(0.40));
        assertThat(b.riskScore()).isEqualTo(60);
        assertThat(b.level()).isEqualTo(RiskLevel.HIGH);
        assertThat(b.alert()).isTrue();
    }

    @Test
    void weakRulePlusAnomalousMlCrossesTheThreshold() {
        assertThat(scorer.score(List.of(rule(30)), ml(0.58)).alert()).isFalse();   // below floor: 0 ML points
        ScoreBreakdown b = scorer.score(List.of(rule(30)), ml(0.66));               // halfway: 20 points
        assertThat(b.mlPoints()).isCloseTo(20.0, org.assertj.core.api.Assertions.within(1e-9));
        assertThat(b.riskScore()).isEqualTo(50);
        assertThat(b.level()).isEqualTo(RiskLevel.MEDIUM);
        assertThat(b.alert()).isTrue();
    }

    @Test
    void mlPointsAreCappedAtCeiling() {
        assertThat(scorer.mlPoints(ml(0.99))).isEqualTo(40.0);
    }

    @Test
    void scoreIsCappedAt100() {
        ScoreBreakdown b = scorer.score(List.of(rule(60), rule(55), rule(45)), ml(0.9));
        assertThat(b.riskScore()).isEqualTo(100);
        assertThat(b.level()).isEqualTo(RiskLevel.CRITICAL);
    }

    @Test
    void mlUnavailableMeansRulesOnly() {
        ScoreBreakdown b = scorer.score(List.of(rule(45)), MlResult.unavailable());
        assertThat(b.mlPoints()).isZero();
        assertThat(b.riskScore()).isEqualTo(45);
    }

    @Test
    void coldStartPayersGetNoMlPoints() {
        assertThat(scorer.score(List.of(rule(30)), ml(0.99), 2).mlPoints()).isZero();
        assertThat(scorer.score(List.of(rule(30)), ml(0.99), 3).mlPoints()).isEqualTo(40.0);
    }

    @Test
    void levelBoundaries() {
        assertThat(scorer.level(39)).isEqualTo(RiskLevel.LOW);
        assertThat(scorer.level(40)).isEqualTo(RiskLevel.MEDIUM);
        assertThat(scorer.level(59)).isEqualTo(RiskLevel.MEDIUM);
        assertThat(scorer.level(60)).isEqualTo(RiskLevel.HIGH);
        assertThat(scorer.level(80)).isEqualTo(RiskLevel.CRITICAL);
    }
}
