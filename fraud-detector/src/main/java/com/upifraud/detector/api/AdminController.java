package com.upifraud.detector.api;

import com.upifraud.detector.dto.Dtos.RuleConfigDto;
import com.upifraud.detector.dto.Dtos.RuleUpdateRequest;
import com.upifraud.detector.service.RuleAdminService;
import jakarta.validation.Valid;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** ADMIN only (enforced in SecurityConfig for /api/admin/**). */
@RestController
@RequestMapping("/api/admin/rules")
public class AdminController {

    private final RuleAdminService rules;

    public AdminController(RuleAdminService rules) {
        this.rules = rules;
    }

    @GetMapping
    public List<RuleConfigDto> list() {
        return rules.list();
    }

    @PutMapping
    public List<RuleConfigDto> update(@Valid @RequestBody RuleUpdateRequest req, @AuthenticationPrincipal Jwt jwt) {
        return rules.update(req.rules(), jwt.getSubject());
    }
}
