package com.upifraud.detector.service;

import com.upifraud.detector.dto.Dtos.AlertStatusMessage;

/** Published inside the action transaction; delivered to WebSocket clients only after it commits. */
public record AlertStatusChangedEvent(AlertStatusMessage message) {
}
