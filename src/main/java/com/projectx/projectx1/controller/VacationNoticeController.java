package com.projectx.projectx1.controller;

import module java.base;
import com.projectx.projectx1.config.DeadlinePolicy;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.entity.entity.DepositSettlement;
import com.projectx.projectx1.dto.entity.entity.VacationNotice;
import com.projectx.projectx1.dto.repo.DepositSettlementRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.VacationNoticeRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;


/**
 * Handles tenant move-out notices, withdrawals, clearance completion, and deposit settlement initiation.
 */
@RestController
@RequestMapping("/api/vacation-notices")
@RequiredArgsConstructor
@Tag(name = "Departure & Clearance", description = "T12, C07, C08, AD10")
public class VacationNoticeController {

    private static final Set<String> ACTIVE = Set.of("SUBMITTED", "ACKNOWLEDGED", "INSPECTION_SCHEDULED");

    private final VacationNoticeRepository notices;

    private final DepositSettlementRepository settlements;

    private final UnitRepository units;

    private final AuthorityService authority;

    private final AuditService audit;

    @Operation(summary = "Submit move-out notice (flags < 30 days as shortNotice)")
    @PreAuthorize("hasRole('TENANT')")
    @Transactional
    @PostMapping
    public ResponseEntity<?> submit(@Valid @RequestBody SubmitNoticeRequest req, @AuthenticationPrincipal Jwt jwt) {
        var tenantId = authority.userId(jwt);

        if (req.intendedMoveOutDate().isBefore(LocalDate.now(DeadlinePolicy.NAIROBI))) {
            return ResponseEntity.badRequest().body(Map.of("error", "intendedMoveOutDate cannot be in the past."));
        }
        var unit = units.findById(req.unitId()).orElse(null);

        if (unit == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Unit not found."));
        if (unit.getStatus() != UnitStatus.OCCUPIED || !Objects.equals(unit.getReservedByTenantId(), tenantId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Notice requires your own OCCUPIED unit."));
        }
        if (notices.existsByTenantIdAndUnitIdAndStatusIn(tenantId, unit.getId(), ACTIVE)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "An active vacation notice already exists."));
        }

        var saved = notices.save(VacationNotice.builder()
                .unitId(unit.getId()).propertyId(unit.getProperty().getId()).tenantId(tenantId)
                .intendedMoveOutDate(req.intendedMoveOutDate())
                .shortNotice(DeadlinePolicy.isShortNotice(req.intendedMoveOutDate()))
                .reason(req.reason().trim()).forwardingContact(req.forwardingContact())
                .status("SUBMITTED").createdAt(Instant.now()).build());

        audit.record("VACATION_NOTICE", saved.getId(), "NEW", "SUBMITTED", tenantId, authority.role(jwt), saved.getPropertyId(), "shortNotice=" + saved.isShortNotice(), saved.getVersion());
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<VacationNotice> list(@AuthenticationPrincipal Jwt jwt) {
        return notices.findByTenantIdOrderByCreatedAtDesc(authority.userId(jwt));
    }

    @Operation(summary = "Withdraw (tenant) or complete (authorized management) — atomic via @Version (QA12)")
    @Transactional
    @PatchMapping("/{id}")
    public ResponseEntity<?> update(@PathVariable UUID id, @Valid @RequestBody UpdateNoticeRequest req, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var n = notices.findById(id).orElse(null);
        if (n == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Notice not found."));
        if ("COMPLETED".equals(n.getStatus()) || "WITHDRAWN".equals(n.getStatus())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Notice is already terminal (" + n.getStatus() + ")."));
        }

        var target = req.status().trim().toUpperCase(Locale.ROOT);
        if ("WITHDRAWN".equals(target)) {
            if (!n.getTenantId().equals(actorId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Only the tenant may withdraw an active notice."));
            }
            n.setStatus("WITHDRAWN");
            notices.save(n);
            audit.record("VACATION_NOTICE", n.getId(), "ACTIVE", "WITHDRAWN", actorId, authority.role(jwt), n.getPropertyId(), req.notes(), n.getVersion());
            return ResponseEntity.ok(n);
        }

        var unit = units.findByIdForUpdate(n.getUnitId()).orElseThrow();
        if (!authority.canCompleteDeparture(actorId, authority.role(jwt), unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Departure completion permission required."));
        }

        if ("COMPLETED".equals(target)) {
            var prior = n.getStatus();
            n.setStatus("COMPLETED");
            notices.save(n);

            // End occupancy; default to AVAILABLE only if unit is cleared/ready
            unit.setReservedByTenantId(null);
            unit.setReservedUntil(null);
            unit.setMoveInChargesCleared(false);
            unit.setActiveLeaseRef(null);
            if (unit.isReadyForListing()) {
                unit.setStatus(UnitStatus.AVAILABLE);
            }
            units.save(unit);

            // Open exactly one settlement record (unique noticeId)
            var settlement = settlements.save(DepositSettlement.builder()
                    .noticeId(n.getId()).tenantId(n.getTenantId()).unitId(unit.getId()).propertyId(n.getPropertyId())
                    .depositHeldMinor(unit.getDepositMinor()).approvedDeductionsMinor(0)
                    .disputedAmountMinor(0).reservedForPayoutMinor(0).refundedPaidMinor(0)
                    .status("CALCULATING").createdAt(Instant.now()).build());

            audit.record("VACATION_NOTICE", n.getId(), prior, "COMPLETED", actorId, authority.role(jwt), n.getPropertyId(), req.notes(), n.getVersion());
            return ResponseEntity.ok(Map.of("notice", n, "settlementId", settlement.getId()));
        }

        n.setStatus(target);
        notices.save(n);
        return ResponseEntity.ok(n);
    }

    @Operation(summary = "Caretaker clears a vacant unit or blocks relisting pending repairs (C08)")
    @PreAuthorize("hasAnyRole('CARETAKER', 'ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping("/units/{unitId}/clearance")
    public ResponseEntity<?> clearVacantUnit(@PathVariable UUID unitId, @RequestBody ClearanceRequest req, @AuthenticationPrincipal Jwt jwt) {
        var unit = units.findByIdForUpdate(unitId).orElse(null);
        if (unit == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Unit not found."));
        if (unit.getStatus() == UnitStatus.OCCUPIED) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Cannot clear an OCCUPIED unit."));
        }
        unit.setReadyForListing(req.ready());
        if (req.ready() && unit.getStatus() != UnitStatus.RESERVED) {
            unit.setStatus(UnitStatus.AVAILABLE);
        }
        units.save(unit);
        audit.record("UNIT_CLEARANCE", unit.getId(), "VACANT", req.ready() ? "READY" : "REPAIRS_REQUIRED", authority.userId(jwt), authority.role(jwt), unit.getProperty().getId(), req.notes(), unit.getVersion());
        return ResponseEntity.ok(Map.of("unitId", unit.getId(), "readyForListing", unit.isReadyForListing(), "status", unit.getStatus()));
    }

    public record SubmitNoticeRequest(@NotNull UUID unitId, @NotNull LocalDate intendedMoveOutDate,
                                      @NotBlank String reason, String forwardingContact) {
    }

    public record UpdateNoticeRequest(@NotBlank String status, String notes) {
    }

    public record ClearanceRequest(boolean ready, UUID blockingWorkOrderId, String notes) {
    }
}