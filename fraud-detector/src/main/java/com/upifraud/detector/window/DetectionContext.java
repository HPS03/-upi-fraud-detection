package com.upifraud.detector.window;

import java.time.Instant;

/**
 * Everything the rules and the ML features know about a transaction's
 * surroundings, read from Redis in one atomic step.
 *
 * "prev*" and "last*" fields describe the payer's history BEFORE this
 * transaction; the window counts INCLUDE it.
 */
public record DetectionContext(
        boolean duplicate,
        int velocityCount,
        int txnCountHistoryWindow,
        long prevTxnCount,
        double prevAmountSum,
        double prevAmountSumSq,
        Double lastLatitude,
        Double lastLongitude,
        Instant lastTimestamp,
        String lastCity,
        int knownDeviceCount,
        boolean deviceKnown,
        int payeeFanInCount,
        int collectTargetCount,
        int roundAmountCount,
        boolean roundCandidate) {

    public static DetectionContext empty() {
        return new DetectionContext(false, 0, 0, 0, 0, 0, null, null, null, null, 0, false, 0, 0, 0, false);
    }

    public double averageAmount() {
        return prevTxnCount == 0 ? 0 : prevAmountSum / prevTxnCount;
    }

    /** Population standard deviation from running sums: sqrt(E[x^2] - E[x]^2). */
    public double stdDevAmount() {
        if (prevTxnCount < 2) {
            return 0;
        }
        double mean = averageAmount();
        double variance = prevAmountSumSq / prevTxnCount - mean * mean;
        return Math.sqrt(Math.max(variance, 0));
    }

    /**
     * A device we have not seen for a payer who DOES have known devices.
     * A brand-new payer has no device history yet, so their first device is
     * not "new" in the account-takeover sense.
     */
    public boolean newDevice() {
        return knownDeviceCount > 0 && !deviceKnown;
    }

    public boolean hasLastLocation() {
        return lastLatitude != null && lastLongitude != null && lastTimestamp != null;
    }
}
