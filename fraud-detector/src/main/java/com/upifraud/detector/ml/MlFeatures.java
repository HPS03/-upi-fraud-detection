package com.upifraud.detector.ml;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Feature vector sent to the ML service. Field names are snake_case to match
 * the Python side. The definitions must stay identical to
 * ml-service/app/features.py, which builds the TRAINING data; a mismatch
 * would be training/serving skew.
 */
public record MlFeatures(
        @JsonProperty("txn_id") String txnId,
        @JsonProperty("amount_zscore") double amountZscore,
        @JsonProperty("hour_of_day") int hourOfDay,
        @JsonProperty("txn_count_10m") int txnCount10m,
        @JsonProperty("is_new_device") int isNewDevice,
        @JsonProperty("distance_from_last_km") double distanceFromLastKm,
        @JsonProperty("payee_fanin_10m") int payeeFanin10m) {
}
