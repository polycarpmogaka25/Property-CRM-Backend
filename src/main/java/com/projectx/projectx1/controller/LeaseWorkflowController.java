package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.LeaseStatus;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.entity.DepositSettlement;
import com.projectx.projectx1.dto.entity.entity.AgentCommissionClaim;
import com.projectx.projectx1.dto.entity.entity.Lease;
import com.projectx.projectx1.dto.entity.Agent;
import com.projectx.projectx1.dto.repo.AgentCommissionClaimRepository;
import com.projectx.projectx1.dto.repo.DepositSettlementRepository;
import com.projectx.projectx1.dto.repo.LeaseRepository;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.UnitHoldRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Manages lease offers, signing, activation, renewal, termination, and related commission claims.
 */
@RestController
@RequestMapping("/api/leases")
@RequiredArgsConstructor
@Tag(name = "Leases", description = "Guarded lease offers, occupancy, notice, departure, and renewal")
public class LeaseWorkflowController {

    private static final Set<String> ACTIVE_HOLD_STATES = Set.of("ACTIVE", "AWAITING_PAYMENT", "PAYMENT_CHECK");

    private final LeaseRepository leases;
    private final UnitRepository units;
    private final UnitHoldRepository holds;
    private final PaymentAttemptRepository payments;
    private final DepositSettlementRepository settlements;
    private final AgentCommissionClaimRepository commissions;
    private final UserRepository users;
    private final AuthorityService authority;
    private final AuditService audit;

    @Operation(summary = "Prepare a lease offer against an active hold")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD', 'AGENT')")
    @Transactional
    @PostMapping("/offers")
    public ResponseEntity<?> createOffer(@Valid @RequestBody CreateOfferRequest request,
                                         @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var unit = units.findByIdForUpdate(request.unitId()).orElse(null);
        if (unit == null) return ResponseEntity.notFound().build();
        if (!authority.hasPropertyAccess(actorId, authority.role(jwt), unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Unit is outside your property scope."));
        }
        var hold = holds.findFirstByUnitIdAndStatusIn(unit.getId(), ACTIVE_HOLD_STATES).orElse(null);
        if (hold == null || !hold.getTenantId().equals(request.tenantId()) || !hold.getExpiresAt().isAfter(Instant.now())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "A live hold for this tenant is required."));
        }
        if (unit.getStatus() != UnitStatus.RESERVED
                || !Objects.equals(unit.getReservedByTenantId(), request.tenantId())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Unit reservation does not match the tenant."));
        }
        if (request.endDate().isBefore(request.startDate())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Lease endDate must be on or after startDate."));
        }
        var expiresAt = request.offerExpiresAt().isBefore(hold.getExpiresAt())
                ? request.offerExpiresAt() : hold.getExpiresAt();
        var lease = leases.save(Lease.builder()
                .unitId(unit.getId())
                .propertyId(unit.getProperty().getId())
                .tenantId(request.tenantId())
                .status(LeaseStatus.AWAITING_START)
                .rentMinor(unit.getRentMinor())
                .depositMinor(unit.getDepositMinor())
                .currency(unit.getCurrency())
                .startDate(request.startDate())
                .endDate(request.endDate())
                .offerExpiresAt(expiresAt)
                .build());
        audit.record("LEASE", lease.getId(), "NEW", LeaseStatus.AWAITING_START.name(), actorId,
                authority.role(jwt), lease.getPropertyId(), "Lease offer prepared", lease.getVersion());
        return ResponseEntity.status(HttpStatus.CREATED).body(lease);
    }

    @Operation(summary = "Tenant signs an unexpired lease offer")
    @PreAuthorize("hasRole('TENANT')")
    @Transactional
    @PostMapping("/{leaseId}/sign")
    public ResponseEntity<?> sign(@PathVariable UUID leaseId, @AuthenticationPrincipal Jwt jwt) {
        var lease = leases.findById(leaseId).orElse(null);
        if (lease == null) return ResponseEntity.notFound().build();
        var actorId = authority.userId(jwt);
        if (!lease.getTenantId().equals(actorId)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        if (lease.getStatus() != LeaseStatus.AWAITING_START)
            return conflict("Only AWAITING_START offers can be signed.");
        if (!lease.getOfferExpiresAt().isAfter(Instant.now()))
            return conflict("Lease offer has expired.");
        lease.setSignedOfferAt(Instant.now());
        var saved = leases.save(lease);
        audit.record("LEASE", saved.getId(), "AWAITING_START", "SIGNED", actorId,
                authority.role(jwt), saved.getPropertyId(), "Tenant signed offer", saved.getVersion());
        return ResponseEntity.ok(saved);
    }

    @Operation(summary = "Record accepted or witnessed-absent handover")
    @PreAuthorize("hasAnyRole('TENANT', 'CARETAKER')")
    @Transactional
    @PostMapping("/{leaseId}/handover")
    public ResponseEntity<?> handover(@PathVariable UUID leaseId, @Valid @RequestBody HandoverRequest request,
                                      @AuthenticationPrincipal Jwt jwt) {
        var lease = leases.findById(leaseId).orElse(null);
        if (lease == null) return ResponseEntity.notFound().build();
        if (lease.getStatus() != LeaseStatus.AWAITING_START)
            return conflict("Handover can only be recorded before lease activation.");
        var actorId = authority.userId(jwt);
        var role = authority.role(jwt);
        if ("ACCEPTED".equals(request.status())) {
            if (role != UserRole.TENANT || !lease.getTenantId().equals(actorId))
                return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        } else if ("ABSENT_WITNESSED".equals(request.status())) {
            var unit = units.findById(lease.getUnitId()).orElseThrow();
            if (role != UserRole.CARETAKER || unit.getProperty().getCaretaker() == null
                    || !unit.getProperty().getCaretaker().getId().equals(actorId)) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Linked caretaker witness required."));
            }
            if (request.evidence() == null || request.evidence().isBlank()
                    || request.witnessNotes() == null || request.witnessNotes().isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Photos and witness notes are required."));
            }
        } else {
            return ResponseEntity.badRequest().body(Map.of("error", "status must be ACCEPTED or ABSENT_WITNESSED."));
        }
        lease.setHandoverStatus(request.status());
        lease.setHandoverEvidence(request.evidence());
        lease.setWitnessNotes(request.witnessNotes());
        var saved = leases.save(lease);
        audit.record("LEASE_HANDOVER", saved.getId(), "PENDING", request.status(), actorId, role,
                saved.getPropertyId(), "Handover recorded", saved.getVersion());
        return ResponseEntity.ok(saved);
    }

    @Operation(summary = "Activate only after signature, cleared initial charges, and accepted/witnessed handover")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping("/{leaseId}/activate")
    public ResponseEntity<?> activate(@PathVariable UUID leaseId, @AuthenticationPrincipal Jwt jwt) {
        var lease = leases.findById(leaseId).orElse(null);
        if (lease == null) return ResponseEntity.notFound().build();
        var actorId = authority.userId(jwt);
        var unit = units.findByIdForUpdate(lease.getUnitId()).orElseThrow();
        if (!authority.hasPropertyAccess(actorId, authority.role(jwt), unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Lease is outside your property scope."));
        }
        if (lease.getStatus() != LeaseStatus.AWAITING_START) return conflict("Only AWAITING_START leases can activate.");
        if (lease.getSignedOfferAt() == null || !lease.getOfferExpiresAt().isAfter(Instant.now())) {
            return conflict("A signed, unexpired offer is required.");
        }
        if (lease.getHandoverStatus() == null
                || !Set.of("ACCEPTED", "ABSENT_WITNESSED").contains(lease.getHandoverStatus())
                || ("ABSENT_WITNESSED".equals(lease.getHandoverStatus())
                && (lease.getHandoverEvidence() == null || lease.getWitnessNotes() == null))) {
            return conflict("Accepted or evidenced absent-witness handover is required.");
        }
        var clearedDeposit = payments.sumClearedByUnitTenantAndPurpose(lease.getUnitId(), lease.getTenantId(), "MOVE_IN_DEPOSIT");
        var clearedRent = payments.sumClearedByUnitTenantAndPurpose(lease.getUnitId(), lease.getTenantId(), "MOVE_IN_RENT");
        if (clearedDeposit < lease.getDepositMinor() || clearedRent < lease.getRentMinor()) {
            return conflict("Initial deposit and rent must be fully cleared before activation.");
        }
        lease.setStatus(LeaseStatus.ACTIVE);
        unit.setStatus(UnitStatus.OCCUPIED);
        unit.setMoveInChargesCleared(true);
        unit.setActiveLeaseRef(lease.getId().toString());
        unit.setReservedUntil(null);
        units.save(unit);
        var saved = leases.save(lease);
        audit.record("LEASE", saved.getId(), "AWAITING_START", "ACTIVE", actorId,
                authority.role(jwt), saved.getPropertyId(), "Initial charges and handover verified", saved.getVersion());
        return ResponseEntity.ok(saved);
    }

    @Operation(summary = "Tenant gives notice on an active lease")
    @PreAuthorize("hasRole('TENANT')")
    @Transactional
    @PostMapping("/{leaseId}/notice")
    public ResponseEntity<?> submitNotice(@PathVariable UUID leaseId, @AuthenticationPrincipal Jwt jwt) {
        var lease = leases.findById(leaseId).orElse(null);
        if (lease == null) return ResponseEntity.notFound().build();
        var actorId = authority.userId(jwt);
        if (!lease.getTenantId().equals(actorId)) return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        if (lease.getStatus() != LeaseStatus.ACTIVE) return conflict("Only ACTIVE leases can receive notice.");
        lease.setStatus(LeaseStatus.NOTICE_GIVEN);
        lease.setNoticeSubmittedAt(Instant.now());
        var saved = leases.save(lease);
        audit.record("LEASE", saved.getId(), "ACTIVE", "NOTICE_GIVEN", actorId,
                authority.role(jwt), saved.getPropertyId(), "Tenant notice submitted", saved.getVersion());
        return ResponseEntity.ok(saved);
    }

    @Operation(summary = "Acknowledge notice or withdraw it, subject to competing reservations")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping("/{leaseId}/notice/{action}")
    public ResponseEntity<?> noticeAction(@PathVariable UUID leaseId, @PathVariable String action,
                                          @AuthenticationPrincipal Jwt jwt) {
        var lease = leases.findById(leaseId).orElse(null);
        if (lease == null) return ResponseEntity.notFound().build();
        var actorId = authority.userId(jwt);
        var unit = units.findByIdForUpdate(lease.getUnitId()).orElseThrow();
        if (!authority.hasPropertyAccess(actorId, authority.role(jwt), unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Lease is outside your property scope."));
        }
        if (lease.getStatus() != LeaseStatus.NOTICE_GIVEN) return conflict("Lease has no active notice.");
        var normalizedAction = action.toLowerCase(java.util.Locale.ROOT);
        if ("acknowledge".equals(normalizedAction)) {
            lease.setNoticeAcknowledgedAt(Instant.now());
            leases.save(lease);
            audit.record("LEASE_NOTICE", lease.getId(), "SUBMITTED", "ACKNOWLEDGED", actorId,
                    authority.role(jwt), lease.getPropertyId(), "Notice acknowledged", lease.getVersion());
            return ResponseEntity.ok(lease);
        }
        if (!"withdraw".equals(normalizedAction)) return ResponseEntity.badRequest().body(Map.of("error", "Action must be acknowledge or withdraw."));
        if (holds.existsByUnitIdAndTenantIdNotAndStatusInAndExpiresAtAfter(
                unit.getId(), lease.getTenantId(), ACTIVE_HOLD_STATES, Instant.now())) {
            return conflict("Another prospect has an active reservation for this unit.");
        }
        lease.setStatus(LeaseStatus.ACTIVE);
        lease.setNoticeSubmittedAt(null);
        lease.setNoticeAcknowledgedAt(null);
        var saved = leases.save(lease);
        audit.record("LEASE", saved.getId(), "NOTICE_GIVEN", "ACTIVE", actorId,
                authority.role(jwt), saved.getPropertyId(), "Notice withdrawal acknowledged", saved.getVersion());
        return ResponseEntity.ok(saved);
    }

    @Operation(summary = "Terminate an active lease for an authorized breach or early exit")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping("/{leaseId}/terminate")
    public ResponseEntity<?> terminate(@PathVariable UUID leaseId, @Valid @RequestBody TerminationRequest request,
                                       @AuthenticationPrincipal Jwt jwt) {
        var lease = leases.findById(leaseId).orElse(null);
        if (lease == null) return ResponseEntity.notFound().build();
        var unit = units.findByIdForUpdate(lease.getUnitId()).orElseThrow();
        var actorId = authority.userId(jwt);
        var role = authority.role(jwt);
        if (!authority.hasPropertyAccess(actorId, role, unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Lease is outside your property scope."));
        }
        if (!Set.of(LeaseStatus.ACTIVE, LeaseStatus.NOTICE_GIVEN).contains(lease.getStatus())) {
            return conflict("Only active leases can be terminated.");
        }
        lease.setStatus(LeaseStatus.TERMINATED);
        var saved = leases.save(lease);
        audit.record("LEASE", saved.getId(), "ACTIVE_OR_NOTICE_GIVEN", "TERMINATED", actorId,
                role, saved.getPropertyId(), request.reason(), saved.getVersion());
        return ResponseEntity.ok(saved);
    }

    @Operation(summary = "End a lease after inspection, clearance, and settlement issuance")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD', 'AGENT', 'CARETAKER')")
    @Transactional
    @PostMapping("/{leaseId}/departure")
    public ResponseEntity<?> completeDeparture(@PathVariable UUID leaseId,
                                               @Valid @RequestBody DepartureRequest request,
                                               @AuthenticationPrincipal Jwt jwt) {
        var lease = leases.findById(leaseId).orElse(null);
        if (lease == null) return ResponseEntity.notFound().build();
        var unit = units.findByIdForUpdate(lease.getUnitId()).orElseThrow();
        var actorId = authority.userId(jwt);
        var role = authority.role(jwt);
        if (!authority.hasPropertyAccess(actorId, role, unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Lease is outside your property scope."));
        }
        if (!Set.of(LeaseStatus.NOTICE_GIVEN, LeaseStatus.TERMINATED).contains(lease.getStatus())) {
            return conflict("Lease must be notice-given or terminated before departure.");
        }
        if (lease.getStatus() == LeaseStatus.NOTICE_GIVEN && lease.getNoticeAcknowledgedAt() == null) {
            return conflict("Landlord or administrator acknowledgement is required before departure.");
        }
        if (!Set.of("COMPLETED", "ABSENT_WITNESSED").contains(request.inspectionStatus())
                || ("ABSENT_WITNESSED".equals(request.inspectionStatus())
                && (request.evidence() == null || request.evidence().isBlank()))) {
            return ResponseEntity.badRequest().body(Map.of("error", "Completed inspection or witnessed absence evidence is required."));
        }
        var settlement = settlements.findById(request.settlementId()).orElse(null);
        if (settlement == null || !settlement.getUnitId().equals(lease.getUnitId())
                || !settlement.getTenantId().equals(lease.getTenantId())) {
            return conflict("A settlement for this lease and tenant is required.");
        }
        if (!request.clearanceConfirmed()) return conflict("Unit clearance must be confirmed before ending the lease.");

        lease.setDepartureInspectionStatus(request.inspectionStatus());
        lease.setDepartureEvidence(request.evidence());
        lease.setClearanceConfirmedAt(Instant.now());
        lease.setSettlementIssuedAt(settlement.getCreatedAt());
        lease.setStatus(LeaseStatus.ENDED);
        unit.setReservedByTenantId(null);
        unit.setReservedUntil(null);
        unit.setActiveLeaseRef(null);
        unit.setMoveInChargesCleared(false);
        unit.setStatus(unit.isReadyForListing() ? UnitStatus.AVAILABLE : UnitStatus.MAINTENANCE);
        units.save(unit);
        var saved = leases.save(lease);
        audit.record("LEASE", saved.getId(), "NOTICE_GIVEN", "ENDED", actorId, role,
                saved.getPropertyId(), "Inspection, clearance, and settlement confirmed", saved.getVersion());
        return ResponseEntity.ok(saved);
    }

    @Operation(summary = "Create a linked renewal without changing the historical lease")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD', 'TENANT')")
    @Transactional
    @PostMapping("/{leaseId}/renewals")
    public ResponseEntity<?> renew(@PathVariable UUID leaseId, @Valid @RequestBody RenewalRequest request,
                                   @AuthenticationPrincipal Jwt jwt) {
        var previous = leases.findById(leaseId).orElse(null);
        if (previous == null) return ResponseEntity.notFound().build();
        var actorId = authority.userId(jwt);
        var role = authority.role(jwt);
        if (role == UserRole.TENANT && !previous.getTenantId().equals(actorId))
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        var unit = units.findById(previous.getUnitId()).orElseThrow();
        if (role != UserRole.TENANT && !authority.hasPropertyAccess(actorId, role, unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Lease is outside your property scope."));
        }
        if (!Set.of(LeaseStatus.ACTIVE, LeaseStatus.NOTICE_GIVEN).contains(previous.getStatus())) {
            return conflict("Only active or notice-given leases can be renewed.");
        }
        if (request.endDate().isBefore(request.startDate())) {
            return ResponseEntity.badRequest().body(Map.of("error", "Lease endDate must be on or after startDate."));
        }
        var renewal = leases.save(Lease.builder()
                .unitId(previous.getUnitId()).propertyId(previous.getPropertyId()).tenantId(previous.getTenantId())
                .previousLeaseId(previous.getId()).status(LeaseStatus.AWAITING_START)
                .rentMinor(previous.getRentMinor()).depositMinor(previous.getDepositMinor())
                .currency(previous.getCurrency()).startDate(request.startDate()).endDate(request.endDate())
                .offerExpiresAt(request.offerExpiresAt()).build());
        audit.record("LEASE", renewal.getId(), "NEW", "AWAITING_START", actorId, role,
                renewal.getPropertyId(), "Renewal linked to " + previous.getId(), renewal.getVersion());
        return ResponseEntity.status(HttpStatus.CREATED).body(renewal);
    }

    @Operation(summary = "Submit agent commission after active lease and initial charges are cleared")
    @PreAuthorize("hasRole('AGENT')")
    @Transactional
    @PostMapping("/{leaseId}/commission-claims")
    public ResponseEntity<?> claimCommission(@PathVariable UUID leaseId, @AuthenticationPrincipal Jwt jwt) {
        var lease = leases.findById(leaseId).orElse(null);
        if (lease == null) return ResponseEntity.notFound().build();
        var actorId = authority.userId(jwt);
        var unit = units.findById(lease.getUnitId()).orElseThrow();
        if (unit.getProperty().getAgent() == null || !unit.getProperty().getAgent().getId().equals(actorId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Only the assigned agent may claim this commission."));
        }
        if (lease.getStatus() != LeaseStatus.ACTIVE) return conflict("Commission is locked until the lease is ACTIVE.");
        var agent = users.findById(actorId).filter(Agent.class::isInstance).map(Agent.class::cast).orElseThrow();
        if (agent.getCommissionRate() == null) return conflict("Agent commission rate is not configured.");
        if (payments.sumClearedByUnitTenantAndPurpose(lease.getUnitId(), lease.getTenantId(), "MOVE_IN_DEPOSIT") < lease.getDepositMinor()
                || payments.sumClearedByUnitTenantAndPurpose(lease.getUnitId(), lease.getTenantId(), "MOVE_IN_RENT") < lease.getRentMinor()) {
            return conflict("Commission remains locked until initial deposit and rent are cleared.");
        }
        if (commissions.existsByLeaseIdAndReversalOfIdIsNull(leaseId)) {
            return conflict("A commission claim already exists for this lease.");
        }
        var amount = BigDecimal.valueOf(lease.getRentMinor())
                .multiply(agent.getCommissionRate())
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP)
                .longValueExact();
        var saved = commissions.save(AgentCommissionClaim.builder()
                .leaseId(leaseId).agentId(actorId).propertyId(lease.getPropertyId())
                .amountMinor(amount).status("CLAIMED").createdAt(Instant.now()).build());
        audit.record("AGENT_COMMISSION", saved.getId(), "NEW", "CLAIMED", actorId,
                authority.role(jwt), saved.getPropertyId(), "Commission calculated from active lease rent", 0L);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @Operation(summary = "Append a commission reversal after early lease termination")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping("/commission-claims/{claimId}/reversals")
    public ResponseEntity<?> reverseCommission(@PathVariable UUID claimId,
                                               @AuthenticationPrincipal Jwt jwt) {
        var claim = commissions.findById(claimId).orElse(null);
        if (claim == null) return ResponseEntity.notFound().build();
        var lease = leases.findById(claim.getLeaseId()).orElseThrow();
        if (lease.getStatus() != LeaseStatus.TERMINATED && lease.getStatus() != LeaseStatus.CANCELLED) {
            return conflict("Commission reversal is permitted only after early cancellation or termination.");
        }
        var unit = units.findById(lease.getUnitId()).orElseThrow();
        var actorId = authority.userId(jwt);
        if (!authority.hasPropertyAccess(actorId, authority.role(jwt), unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Lease is outside your property scope."));
        }
        if (commissions.existsByReversalOfId(claim.getId())) return conflict("A commission reversal already exists.");
        var reversal = commissions.save(AgentCommissionClaim.builder()
                .leaseId(claim.getLeaseId()).agentId(claim.getAgentId()).propertyId(claim.getPropertyId())
                .amountMinor(-claim.getAmountMinor()).status("REVERSAL").reversalOfId(claim.getId())
                .createdAt(Instant.now()).build());
        audit.record("AGENT_COMMISSION", reversal.getId(), "CLAIMED", "REVERSAL", actorId,
                authority.role(jwt), reversal.getPropertyId(), "Early lease termination adjustment", 0L);
        return ResponseEntity.status(HttpStatus.CREATED).body(reversal);
    }

    private ResponseEntity<?> conflict(String message) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", message));
    }

    public record CreateOfferRequest(@NotNull UUID unitId, @NotNull UUID tenantId,
                                     @NotNull LocalDate startDate, @NotNull LocalDate endDate,
                                     @NotNull @Future Instant offerExpiresAt) {
    }

    public record HandoverRequest(@NotNull String status, String evidence, String witnessNotes) {
    }

    public record RenewalRequest(@NotNull LocalDate startDate, @NotNull LocalDate endDate,
                                 @NotNull @Future Instant offerExpiresAt) {
    }

    public record TerminationRequest(@NotNull String reason) {
    }

    public record DepartureRequest(@NotNull String inspectionStatus, String evidence,
                                   boolean clearanceConfirmed, @NotNull UUID settlementId) {
    }
}
