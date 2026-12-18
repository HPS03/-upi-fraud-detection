package com.upifraud.detector.scoring;

import com.upifraud.detector.config.DetectionProperties;
import com.upifraud.detector.ml.MlResult;
import com.upifraud.detector.rules.RuleResult;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * riskScore = min(100, rulePoints + mlPoints)
 *
 *   rulePoints = sum of the weights of the rules that fired
 *   mlPoints   = maxPoints * clamp((mlScore - floor) / (ceiling - floor), 0, 1)
 *                (0 when the ML service is unavailable: rules-only fallback)
 *
 * Additive points rather than a weighted average because:
 *  * one strong rule (impossible travel = 60) should alert on its own, even if
 *    the ML model thinks the transaction looks normal;
 *  * ML can lift a weak rule over the threshold, or flag an unknown pattern no
 *    rule covers, but it can never push the score down;
 *  * if ML is down, the rule part is unchanged, so behaviour degrades
 *    gracefully instead of every score shifting.
 */
@Component
public class RiskScorer {

    private final DetectionProperties props;

    public RiskScorer(DetectionProperties props) {
        this.props = props;
    }

    public ScoreBreakdown score(List<RuleResult> fired, MlResult ml) {
        return score(fired, ml, Long.MAX_VALUE);
    }

    /**
     * Cold start: the strongest ML features ("amount vs this user's usual",
     * "distance from the last payment") are undefined for a payer with almost
     * no history, and such payers look unusual to the model simply for being
     * new. Below minHistory previous payments, ML adds no points: those payers
     * are scored on rules only. The ML score is still stored and shown to
     * analysts.
     */
    public ScoreBreakdown score(List<RuleResult> fired, MlResult ml, long payerHistory) {
        double rulePoints = fired.stream().mapToDouble(RuleResult::weight).sum();
        double mlPoints = payerHistory >= props.ml().minHistory() ? mlPoints(ml) : 0;
        int score = (int) Math.min(100, Math.round(rulePoints + mlPoints));
        return new ScoreBreakdown(score, level(score), rulePoints, mlPoints, score >= props.alertThreshold());
    }

    public double mlPoints(MlResult ml) {
        if (ml == null || !ml.available() || ml.score() == null) {
            return 0;
        }
        DetectionProperties.Ml cfg = props.ml();
        double span = Math.max(cfg.scoreCeiling() - cfg.scoreFloor(), 1e-9);
        double scaled = (ml.score() - cfg.scoreFloor()) / span;
        return cfg.maxPoints() * Math.max(0, Math.min(1, scaled));
    }

    public RiskLevel level(int score) {
        DetectionProperties.Levels l = props.levels();
        if (score >= l.critical()) {
            return RiskLevel.CRITICAL;
        }
        if (score >= l.high()) {
            return RiskLevel.HIGH;
        }
        if (score >= l.medium()) {
            return RiskLevel.MEDIUM;
        }
        return RiskLevel.LOW;
    }
}
