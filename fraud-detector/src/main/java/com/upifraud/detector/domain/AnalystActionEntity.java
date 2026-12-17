package com.upifraud.detector.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.Immutable;

import java.time.Instant;

/** One row per analyst decision. @Immutable: the audit trail is append-only. */
@Entity
@Immutable
@Table(name = "analyst_actions")
public class AnalystActionEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "alert_id")
    private AlertEntity alert;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id")
    private UserEntity user;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ActionType action;

    @Enumerated(EnumType.STRING)
    @Column(name = "previous_status", nullable = false, length = 20)
    private AlertStatus previousStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "new_status", nullable = false, length = 20)
    private AlertStatus newStatus;

    private String note;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected AnalystActionEntity() {
    }

    public AnalystActionEntity(AlertEntity alert, UserEntity user, ActionType action, AlertStatus previousStatus,
                               String note, Instant createdAt) {
        this.alert = alert;
        this.user = user;
        this.action = action;
        this.previousStatus = previousStatus;
        this.newStatus = action.resultingStatus();
        this.note = note;
        this.createdAt = createdAt;
    }

    public Long getId() { return id; }
    public AlertEntity getAlert() { return alert; }
    public UserEntity getUser() { return user; }
    public ActionType getAction() { return action; }
    public AlertStatus getPreviousStatus() { return previousStatus; }
    public AlertStatus getNewStatus() { return newStatus; }
    public String getNote() { return note; }
    public Instant getCreatedAt() { return createdAt; }
}
