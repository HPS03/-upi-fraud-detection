package com.upifraud.detector.ml;

import java.util.List;

/** Scores a batch of feature vectors. Implementations must never throw: on failure they return unavailable results. */
public interface MlScorer {

    List<MlResult> score(List<MlFeatures> batch);
}
