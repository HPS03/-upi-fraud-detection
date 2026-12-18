package com.upifraud.detector.persistence;

import com.upifraud.detector.pipeline.ScoredTransaction;

import java.time.Instant;

public record CreatedAlert(long alertId, Instant createdAt, ScoredTransaction scored) {
}
