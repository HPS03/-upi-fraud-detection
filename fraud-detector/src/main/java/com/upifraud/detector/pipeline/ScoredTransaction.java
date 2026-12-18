package com.upifraud.detector.pipeline;

import com.upifraud.detector.ingest.TransactionEvent;
import com.upifraud.detector.ml.MlResult;
import com.upifraud.detector.rules.RuleResult;
import com.upifraud.detector.scoring.ScoreBreakdown;
import com.upifraud.detector.window.DetectionContext;

import java.util.List;

/** A transaction with everything decided about it. {@code reasons} includes the ML_ANOMALY pseudo-rule when ML added points. */
public record ScoredTransaction(TransactionEvent event, DetectionContext context, List<RuleResult> reasons,
                                MlResult ml, ScoreBreakdown score) {

    public List<String> triggeredRuleCodes() {
        return reasons.stream().map(RuleResult::ruleCode).toList();
    }
}
