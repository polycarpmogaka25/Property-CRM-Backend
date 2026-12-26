package com.projectx.projectx1.controller;

import com.projectx.projectx1.config.DeadlinePolicy;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.entity.entity.ListingVersion;
import com.projectx.projectx1.dto.entity.entity.UnitHold;
import com.projectx.projectx1.dto.repo.ListingVersionRepository;
import com.projectx.projectx1.dto.repo.UnitHoldRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.*;

/**
 * Manages public unit availability search, listing version approvals, and tenant unit holds.
 */
@RestController
@RequestMapping("/api/units")
@RequiredArgsConstructor
@Tag(name = "Inventory & Holds", description = "Inventory & Holds")
public class UnitWorkflowController {

    private static final Set<String> LIVE_HOLD_STATES = Set.of("ACTIVE", "AWAITING_PAYMENT", "PAYMENT_CHECK");

    private final UnitRepository unitRepo;

    private final UnitHoldRepository holdRepo;

    private final ListingVersionRepository listingRepo;

    private final AuthorityService authority;

    private final AuditService auditService;

    @SecurityRequirements
    @Operation(summary = "Compare available, ready units without exposing tenant PII")
    @Transactional(readOnly = true)
    @GetMapping("/available")
    public ResponseEntity<List> searchAvailable(@RequestParam(required = false) String propertyName, @RequestParam(required = false) Long maxRentMinor) {

        var units = unitRepo.findAll().stream()
                .filter(u -> u.getStatus() == UnitStatus.AVAILABLE && u.isReadyForListing() && !u.isArchived())
                .filter(u -> maxRentMinor == null || u.getRentMinor() <= maxRentMinor)
                .filter(u -> propertyName == null || (u.getProperty() != null
                        && u.getProperty().getName().toLowerCase(Locale.ROOT).contains(propertyName.toLowerCase(Locale.ROOT))))
                .map(u -> Map.<String, Object>of(
                        "unitId", u.getId(),
                        "unitNumber", u.getUnitNumber(),
                        "propertyId", u.getProperty() != null ? u.getProperty().getId() : "",
                        "propertyName", u.getProperty() != null ? u.getProperty().getName() : "",
                        "rentMinor", u.getRentMinor(),
                        "depositMinor", u.getDepositMinor(),
                        "currency", u.getCurrency() == null ? "KES" : u.getCurrency(),
                        "lastAvailabilityCheckAt", Instant.now()
                ))
                .toList();

        return ResponseEntity.ok(units);
    }

    @Operation(summary = "Submit a listing version for approval")
    @PreAuthorize("hasAnyRole('AGENT', 'LANDLORD', 'ADMIN')")
    @Transactional
    @PostMapping("/{unitId}/listing-versions")
    public ResponseEntity<?> submitListing(@PathVariable UUID unitId, @Valid @RequestBody SubmitListingRequest req, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var unit = unitRepo.findById(unitId).orElse(null);
        if (unit == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Unit not found."));
        if (unit.isArchived())
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Archived units cannot be listed."));
        if (!authority.hasPropertyAccess(actorId, authority.role(jwt), unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Not assigned to this property."));
        }

        int nextVer = listingRepo.countByUnitId(unitId) + 1;
        var saved = listingRepo.save(ListingVersion.builder()
                .unitId(unitId)
                .propertyId(unit.getProperty().getId())
                .versionNo(nextVer)
                .rentMinor(req.rentMinor())
                .depositMinor(req.depositMinor())
                .currency(req.currency().toUpperCase(Locale.ROOT))
                .submittedBy(actorId)
                .status("SUBMITTED")
                .createdAt(Instant.now())
                .build());

        auditService.record("LISTING_VERSION", saved.getId(), "NEW", "SUBMITTED", actorId, authority.role(jwt), unit.getProperty().getId(), "v" + nextVer, 0L);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @Operation(summary = "Approve or reject a listing version (AD02, independent reviewer)")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PatchMapping("/listing-versions/{versionId}/decision")
    public ResponseEntity<?> decideListing(@PathVariable UUID versionId, @Valid @RequestBody ListingDecisionRequest req, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var lv = listingRepo.findById(versionId).orElse(null);
        if (lv == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Listing version not found."));
        if (!"SUBMITTED".equals(lv.getStatus())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Listing version is already " + lv.getStatus()));
        }

        var unit = unitRepo.findById(lv.getUnitId()).orElseThrow();
        if (!authority.canActIndependently(actorId, authority.role(jwt), lv.getSubmittedBy(), unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Independent reviewer required."));
        }

        String decision = req.decision().trim().toUpperCase(Locale.ROOT);
        if ("APPROVED".equals(decision)) {
            if (!unit.isReadyForListing()) {
                return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Unit is not cleared/ready for listing."));
            }
            unit.setRentMinor(lv.getRentMinor());
            unit.setDepositMinor(lv.getDepositMinor());
            unit.setCurrency(lv.getCurrency());
            unit.setLastAvailabilityCheckAt(Instant.now());
            unitRepo.save(unit);
        }

        lv.setStatus(decision);
        lv.setDecidedBy(actorId);
        lv.setReason(req.reason());
        listingRepo.save(lv);
        auditService.record("LISTING_VERSION", lv.getId(), "SUBMITTED", decision, actorId, authority.role(jwt), lv.getPropertyId(), req.reason(), 0L);

        return ResponseEntity.ok(lv);
    }

    @Operation(summary = "Atomically lock and reserve an AVAILABLE unit with a timed hold")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD', 'AGENT')")
    @Transactional
    @PostMapping("/{id}/reserve")
    public ResponseEntity<?> reserveUnit(@PathVariable UUID id, @Valid @RequestBody ReserveRequest req, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        // Pessimistic write lock serializes concurrent reservation calls
        var unit = unitRepo.findByIdForUpdate(id).orElse(null);
        if (unit == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Unit not found."));
        if (!authority.hasPropertyAccess(actorId, authority.role(jwt), unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Out of property scope."));
        }
        if (unit.getStatus() != UnitStatus.AVAILABLE || unit.isArchived()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Unit is " + unit.getStatus() + " and cannot be reserved."));
        }
        if (holdRepo.findFirstByUnitIdAndStatusIn(id, LIVE_HOLD_STATES).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Unit already has an active hold."));
        }

        Instant expiresAt = req.expiresAt() != null ? req.expiresAt() : Instant.now().plus(DeadlinePolicy.HOLD_WINDOW);
        var hold = holdRepo.save(UnitHold.builder()
                .unitId(unit.getId())
                .propertyId(unit.getProperty().getId())
                .tenantId(req.tenantId())
                .approvedBy(actorId)
                .status("ACTIVE")
                .expiresAt(expiresAt)
                .createdAt(Instant.now())
                .build());

        unit.setStatus(UnitStatus.RESERVED);
        unit.setReservedByTenantId(req.tenantId());
        unit.setReservedUntil(expiresAt);
        unitRepo.save(unit);

        auditService.record("UNIT_HOLD", hold.getId(), "AVAILABLE", "RESERVED", actorId, authority.role(jwt), unit.getProperty().getId(), req.reason(), hold.getVersion());
        return ResponseEntity.status(HttpStatus.CREATED).body(hold);
    }

    public record SubmitListingRequest(@Positive long rentMinor, @PositiveOrZero long depositMinor,
                                       @NotBlank String currency) {
    }

    public record ListingDecisionRequest(@NotBlank String decision, String reason) {
    }

    public record ReserveRequest(@NotNull UUID tenantId, @Future Instant expiresAt, String reason) {
    }
}