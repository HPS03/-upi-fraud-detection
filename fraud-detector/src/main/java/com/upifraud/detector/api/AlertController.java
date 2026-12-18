package com.upifraud.detector.api;

import com.upifraud.detector.domain.AlertStatus;
import com.upifraud.detector.dto.Dtos.ActionRequest;
import com.upifraud.detector.dto.Dtos.AlertDetailDto;
import com.upifraud.detector.dto.Dtos.AlertSummaryDto;
import com.upifraud.detector.dto.Dtos.PageResponse;
import com.upifraud.detector.service.AlertActionService;
import com.upifraud.detector.service.AlertFilter;
import com.upifraud.detector.service.AlertQueryService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@Validated
@RestController
@RequestMapping("/api/alerts")
public class AlertController {

    private final AlertQueryService queries;
    private final AlertActionService actions;

    public AlertController(AlertQueryService queries, AlertActionService actions) {
        this.queries = queries;
        this.actions = actions;
    }

    /**
     * GET /api/alerts?riskLevel=HIGH,CRITICAL&status=OPEN&rule=VELOCITY&from=...&to=...&vpa=mule&page=0&size=50&sort=risk
     * sort: "risk" (default: riskiest first, then newest) or "recent".
     */
    @GetMapping
    public PageResponse<AlertSummaryDto> list(
            @RequestParam(required = false) List<String> riskLevel,
            @RequestParam(required = false) List<AlertStatus> status,
            @RequestParam(required = false) String rule,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String vpa,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(200) int size,
            @RequestParam(defaultValue = "risk") String sort) {
        Sort order = "recent".equalsIgnoreCase(sort)
                ? Sort.by(Sort.Order.desc("createdAt"))
                : Sort.by(Sort.Order.desc("riskScore"), Sort.Order.desc("createdAt"));
        return queries.list(new AlertFilter(riskLevel, status, rule, from, to, vpa), PageRequest.of(page, size, order));
    }

    @GetMapping("/{id}")
    public AlertDetailDto get(@PathVariable long id) {
        return queries.detail(id);
    }

    @PostMapping("/{id}/action")
    public AlertDetailDto act(@PathVariable long id, @Valid @RequestBody ActionRequest req, @AuthenticationPrincipal Jwt jwt) {
        return actions.act(id, req, jwt.getSubject());
    }
}
