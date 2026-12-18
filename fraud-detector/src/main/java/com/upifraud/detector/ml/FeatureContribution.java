package com.upifraud.detector.ml;

/** One feature's share of the anomaly score, as explained by the ML service. */
public record FeatureContribution(String feature, double value, double contribution) {
}
