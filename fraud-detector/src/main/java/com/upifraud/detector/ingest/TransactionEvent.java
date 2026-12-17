package com.upifraud.detector.ingest;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * A transaction as published by the simulator on {@code upi-transactions}.
 * This record is the wire contract; validation runs before any processing so a
 * malformed event goes to the dead-letter topic instead of breaking the batch.
 */
public record TransactionEvent(
        @NotBlank @Size(max = 64) String txnId,
        @NotBlank @Size(max = 100) String payerVpa,
        @NotBlank @Size(max = 100) String payeeVpa,
        @NotNull @Positive @DecimalMax("999999999999.99") BigDecimal amount,
        @NotNull Instant timestamp,
        @Size(max = 64) String deviceId,
        @Size(max = 45) String ipAddress,
        Double latitude,
        Double longitude,
        @Size(max = 80) String city,
        @NotNull TxnType txnType,
        @Size(max = 50) String merchantCategory,
        @Size(max = 20) String bankCode,
        // Ground truth from the simulator: persisted for evaluation, NEVER read by detection.
        @Size(max = 40) String simulatedLabel,
        Long producedAtMs) {

    public static final String P2P = "P2P";

    public boolean isPay() {
        return txnType == TxnType.PAY;
    }

    public boolean isCollect() {
        return txnType == TxnType.COLLECT;
    }

    /** Person-to-person transfer (no merchant category, or explicitly P2P). */
    public boolean isP2P() {
        return merchantCategory == null || merchantCategory.isBlank() || P2P.equalsIgnoreCase(merchantCategory);
    }

    public boolean hasLocation() {
        return latitude != null && longitude != null;
    }
}
