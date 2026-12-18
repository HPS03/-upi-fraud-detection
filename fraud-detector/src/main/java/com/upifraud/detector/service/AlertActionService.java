package com.upifraud.detector.service;

import com.upifraud.detector.domain.ActionType;
import com.upifraud.detector.domain.AlertEntity;
import com.upifraud.detector.domain.AlertStatus;
import com.upifraud.detector.domain.AnalystActionEntity;
import com.upifraud.detector.domain.UserEntity;
import com.upifraud.detector.dto.Dtos.ActionRequest;
import com.upifraud.detector.dto.Dtos.AlertDetailDto;
import com.upifraud.detector.dto.Dtos.AlertStatusMessage;
import com.upifraud.detector.exception.BadRequestException;
import com.upifraud.detector.exception.NotFoundException;
import com.upifraud.detector.repository.AlertRepository;
import com.upifraud.detector.repository.AnalystActionRepository;
import com.upifraud.detector.repository.UserRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.time.Clock;
import java.time.Instant;

/**
 * Analyst triage. In ONE database transaction: change the alert status
 * (optimistic lock) and append the audit row. The WebSocket broadcast is a
 * @TransactionalEventListener(AFTER_COMMIT), so other analysts never see a
 * status change that was rolled back.
 */
@Service
public class AlertActionService {

    public static final String UPDATES_DESTINATION = "/topic/alert-updates";

    private final AlertRepository alerts;
    private final AnalystActionRepository actions;
    private final UserRepository users;
    private final ApplicationEventPublisher events;
    private final SimpMessagingTemplate stomp;
    private final AlertQueryService queries;
    private final Clock clock;

    public AlertActionService(AlertRepository alerts, AnalystActionRepository actions, UserRepository users,
                              ApplicationEventPublisher events, SimpMessagingTemplate stomp,
                              AlertQueryService queries, Clock clock) {
        this.alerts = alerts;
        this.actions = actions;
        this.users = users;
        this.events = events;
        this.stomp = stomp;
        this.queries = queries;
        this.clock = clock;
    }

    @Transactional
    public AlertDetailDto act(long alertId, ActionRequest req, String username) {
        AlertEntity alert = alerts.findById(alertId).orElseThrow(() -> new NotFoundException("Alert " + alertId + " not found"));
        UserEntity analyst = users.findByUsername(username).orElseThrow(() -> new NotFoundException("User not found"));
        ActionType action = req.action();
        if (alert.getStatus() == action.resultingStatus()) {
            throw new BadRequestException("Alert is already " + alert.getStatus());
        }
        Instant now = clock.instant();
        AlertStatus previous = alert.applyAction(action, analyst, now);
        String note = req.note() == null || req.note().isBlank() ? null : req.note().trim();
        actions.save(new AnalystActionEntity(alert, analyst, action, previous, note, now));
        alerts.saveAndFlush(alert);   // flush now so a version conflict surfaces here as 409, not at commit

        events.publishEvent(new AlertStatusChangedEvent(new AlertStatusMessage(alertId, alert.getStatus().name(),
                previous.name(), action.name(), username, note, now)));
        return queries.detail(alertId);
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void broadcast(AlertStatusChangedEvent event) {
        stomp.convertAndSend(UPDATES_DESTINATION, event.message());
    }
}
