package com.upifraud.detector.ml;

import java.util.List;

/** ML verdict for one transaction. {@code available=false} means rules-only scoring. */
public record MlResult(boolean available, Double score, List<FeatureContribution> topFeatures) {

    private static final MlResult UNAVAILABLE = new MlResult(false, null, List.of());

    public MlResult {
        topFeatures = topFeatures == null ? List.of() : List.copyOf(topFeatures);
    }

    public static MlResult unavailable() {
        return UNAVAILABLE;
    }
}
