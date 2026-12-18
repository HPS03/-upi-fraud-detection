package com.upifraud.detector.ml;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/** Used when detection.ml.enabled=false: every transaction is scored on rules only. */
@Component
@ConditionalOnProperty(name = "detection.ml.enabled", havingValue = "false")
public class UnavailableMlScorer implements MlScorer {

    @Override
    public List<MlResult> score(List<MlFeatures> batch) {
        return Collections.nCopies(batch.size(), MlResult.unavailable());
    }
}
