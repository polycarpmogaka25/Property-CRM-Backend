package com.projectx.projectx1.controller;

import module java.base;
import com.projectx.projectx1.dto.repo.AuditEventRepository;
import com.projectx.projectx1.dto.repo.ReconciliationCaseRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes admin endpoints for viewing property audit trails and open reconciliation items.
 */
@RestController
@RequestMapping("/api/admin/audit")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
@Tag(name = "Overdue Audit", description = "overdue items and trail exports")
public class AuditQueueController {

    private final AuditEventRepository auditRepo;

    private final ReconciliationCaseRepository reconRepo;

    private final AuthorityService authority;

    private final AuditService auditService;

    @Operation(summary = "View property audit history and open reconciliation backlog")
    @Transactional(readOnly = true)
    @GetMapping("/overview")
    public Map<String, Object> overview(@RequestParam(required = false) UUID propertyId, @AuthenticationPrincipal Jwt jwt) {
        var openRecon = reconRepo.findByStatusOrderByDueAtAsc("OPEN");
        var events = propertyId != null
                ? auditRepo.findByPropertyIdOrderByOccurredAtUtcDesc(propertyId)
                : auditRepo.findAll();

        auditService.record("AUDIT_EXPORT", UUID.randomUUID(), "QUERY", "EXPORTED",
                authority.userId(jwt), authority.role(jwt), propertyId, "rows=" + events.size(), 0L);

        return Map.of("openReconciliationCount", openRecon.size(), "openReconciliation", openRecon, "auditEvents", events);
    }
}

