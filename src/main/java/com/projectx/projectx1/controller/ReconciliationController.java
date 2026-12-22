package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.repo.ReconciliationCase;
import com.projectx.projectx1.dto.repo.ReconciliationCaseRepository;
import com.projectx.projectx1.service.AuthorityService;
import com.projectx.projectx1.service.AuditService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@RestController
@RequestMapping("/api/reconciliation")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
@Tag(name = "Reconciliation", description = "AD06 M-Pesa exception handling")
class ReconciliationController {

    private final ReconciliationCaseRepository reconRepo;
    private final AuthorityService authority;
    private final AuditService audit;

    public record ResolveReconRequest(@NotBlank String outcome, @NotBlank String resolutionNotes) {}

    @GetMapping
    @Transactional(readOnly = true)
    public List<ReconciliationCase> listOpen(@RequestParam(defaultValue = "OPEN") String status) {
        return reconRepo.findByStatusOrderByDueAtAsc(status.toUpperCase(Locale.ROOT));
    }

    @PatchMapping("/{caseId}")
    @Transactional
    public ResponseEntity<?> resolve(@PathVariable UUID caseId, @Valid @RequestBody ResolveReconRequest req, @AuthenticationPrincipal Jwt jwt) {
        var rc = reconRepo.findById(caseId).orElse(null);
        if (rc == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Case not found."));
        if (!"OPEN".equals(rc.getStatus())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Case already closed as " + rc.getStatus()));
        }
        String outcome = req.outcome().trim().toUpperCase(Locale.ROOT);
        if (!Set.of("MATCHED", "CONFIRMED_FAILED", "DUPLICATE", "RETURNED").contains(outcome)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Outcome must be MATCHED, CONFIRMED_FAILED, DUPLICATE, or RETURNED."));
        }
        rc.setStatus(outcome);
        rc.setResolvedBy(authority.userId(jwt));
        rc.setResolutionNotes(req.resolutionNotes());
        reconRepo.save(rc);
        audit.record("RECONCILIATION", rc.getId(), "OPEN", outcome, authority.userId(jwt), authority.role(jwt), rc.getPropertyId(), req.resolutionNotes(), rc.getVersion());
        return ResponseEntity.ok(rc);
    }
}