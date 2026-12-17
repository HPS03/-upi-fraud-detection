package com.upifraud.detector.domain;

/** What an analyst can do to an alert, and the status each action leads to. */
public enum ActionType {
    MARK_FRAUD(AlertStatus.FRAUD),
    MARK_SAFE(AlertStatus.SAFE),
    ESCALATE(AlertStatus.ESCALATED);

    private final AlertStatus resultingStatus;

    ActionType(AlertStatus resultingStatus) {
        this.resultingStatus = resultingStatus;
    }

    public AlertStatus resultingStatus() {
        return resultingStatus;
    }
}
