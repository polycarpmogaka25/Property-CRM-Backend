package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.entity.entity.PayoutAttempt;
import com.projectx.projectx1.dto.entity.entity.RefundObligation;
import com.projectx.projectx1.dto.repo.DepositSettlementRepository;
import com.projectx.projectx1.dto.repo.PayoutAttemptRepository;
import com.projectx.projectx1.dto.repo.RefundObligationRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * Handles deposit settlement refund approvals and dual-controlled payout execution.
 */
@RestController
@RequestMapping("/api/settlements")
@RequiredArgsConstructor
@Tag(name = "Settlements & Payouts", description = "Settlements & Payouts")
public class SettlementAndPayoutController {

    private final DepositSettlementRepository settlements;

    private final RefundObligationRepository obligations;

    private final PayoutAttemptRepository payouts;

    private final UnitRepository units;

    private final AuthorityService authority;

    private final AuditService audit;

    @Operation(summary = "Independently approve deductions and reserve undisputed refund funds")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping("/{settlementId}/approve-refund")
    public ResponseEntity<?> approveRefund(@PathVariable UUID settlementId, @Valid @RequestBody ApproveRefundRequest req, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var s = settlements.findById(settlementId).orElse(null);
        if (s == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Settlement not found."));
        var unit = units.findById(s.getUnitId()).orElseThrow();
        if (!authority.hasPropertyAccess(actorId, authority.role(jwt), unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Settlement is outside your property scope."));
        }
        var landlord = unit.getProperty().getLandlord();
        if (landlord.getTaxPin() == null || landlord.getTaxPin().isBlank()
                || landlord.getPayoutAccount() == null || landlord.getPayoutAccount().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Landlord tax PIN and payout account are required for payout approval."));
        }
        if (!authority.canApproveAmount(actorId, authority.role(jwt), unit.getProperty(), req.refundMinor(), req.proposedById())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Independent financial approval within ceiling required."));
        }

        var available = s.getDepositHeldMinor() - req.approvedDeductionsMinor() - req.disputedMinor()
                - s.getRefundedPaidMinor() - s.getReservedForPayoutMinor();
        if (req.refundMinor() > available) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Refund exceeds available unreserved deposit.", "availableMinor", Math.max(0, available)));
        }

        s.setApprovedDeductionsMinor(req.approvedDeductionsMinor());
        s.setDisputedAmountMinor(req.disputedMinor());
        s.setReservedForPayoutMinor(s.getReservedForPayoutMinor() + req.refundMinor());
        s.setStatus(req.disputedMinor() > 0 ? "DISPUTED" : "PAYOUT_DUE");
        settlements.save(s);

        var ob = obligations.save(RefundObligation.builder()
                .settlementId(s.getId()).propertyId(s.getPropertyId()).recipientId(s.getTenantId())
                .maskedDestination(req.maskedDestination()).amountMinor(req.refundMinor())
                .proposedBy(req.proposedById()).approvedBy(actorId).status("APPROVED").createdAt(Instant.now()).build());

        audit.record("REFUND_OBLIGATION", ob.getId(), "NEW", "APPROVED", actorId, authority.role(jwt), s.getPropertyId(), "Reserved " + req.refundMinor(), ob.getVersion());
        return ResponseEntity.status(HttpStatus.CREATED).body(ob);
    }

    @Operation(summary = "Start exactly-once payout attempt (blocks concurrent execution while pending/reconciling")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    @PostMapping("/obligations/{obligationId}/execute")
    public ResponseEntity<?> executePayout(@PathVariable UUID obligationId, @Valid @RequestBody ExecutePayoutRequest req, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var ob = obligations.findById(obligationId).orElse(null);
        if (ob == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Obligation not found."));
        if (!"APPROVED".equals(ob.getStatus())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Obligation cannot execute in state " + ob.getStatus()));
        }
        if (ob.getApprovedBy() == null || ob.getApprovedBy().equals(actorId)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Payout execution requires an administrator different from the approver."));
        }
        var settlement = settlements.findById(ob.getSettlementId()).orElseThrow();
        var unit = units.findById(settlement.getUnitId()).orElseThrow();
        var landlord = unit.getProperty().getLandlord();
        if (landlord.getTaxPin() == null || landlord.getTaxPin().isBlank()
                || landlord.getPayoutAccount() == null || landlord.getPayoutAccount().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Landlord tax PIN and payout account are required before payout execution."));
        }
        if (payouts.existsByExecutionReference(req.executionReference())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Duplicate executionReference."));
        }

        var attempt = payouts.save(PayoutAttempt.builder()
                .obligationId(ob.getId()).executionReference(req.executionReference())
                .status("PENDING").executedBy(actorId).createdAt(Instant.now()).build());
        ob.setStatus("PAYOUT_PENDING");
        obligations.save(ob);
        audit.record("PAYOUT_ATTEMPT", attempt.getId(), "NEW", "PENDING", actorId, authority.role(jwt),
                ob.getPropertyId(), "Payout execution initiated", 0L);
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(attempt);
    }

    @Operation(summary = "Confirm payout outcome — failure leaves obligation open for linked retry")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    @PostMapping("/payouts/{attemptId}/confirm")
    public ResponseEntity<?> confirmPayout(@PathVariable UUID attemptId, @Valid @RequestBody ConfirmPayoutRequest req, @AuthenticationPrincipal Jwt jwt) {
        var p = payouts.findById(attemptId).orElse(null);
        if (p == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Payout attempt not found."));
        var ob = obligations.findById(p.getObligationId()).orElseThrow();
        var s = settlements.findById(ob.getSettlementId()).orElseThrow();

        if (req.succeeded()) {
            p.setStatus("COMPLETED");
            p.setProviderReceipt(req.providerReceipt());
            ob.setStatus("PAID");
            s.setReservedForPayoutMinor(s.getReservedForPayoutMinor() - ob.getAmountMinor());
            s.setRefundedPaidMinor(s.getRefundedPaidMinor() + ob.getAmountMinor());
            if (s.getDisputedAmountMinor() == 0 && s.getReservedForPayoutMinor() == 0
                    && s.getRefundedPaidMinor() + s.getApprovedDeductionsMinor() == s.getDepositHeldMinor()) {
                s.setStatus("SETTLED");
            }
        } else {
            p.setStatus("FAILED");
            p.setFailureReason(req.failureReason());
            ob.setStatus("APPROVED"); // Re-opens obligation for a linked new attempt
        }
        payouts.save(p);
        obligations.save(ob);
        settlements.save(s);
        audit.record("PAYOUT", p.getId(), "PENDING", p.getStatus(), authority.userId(jwt), authority.role(jwt), ob.getPropertyId(), req.succeeded() ? req.providerReceipt() : req.failureReason(), ob.getVersion());
        return ResponseEntity.ok(Map.of("payout", p, "obligationStatus", ob.getStatus(), "settlementStatus", s.getStatus()));
    }

    public record ApproveRefundRequest(@PositiveOrZero long approvedDeductionsMinor, @PositiveOrZero long disputedMinor,
                                       @Positive long refundMinor, @NotBlank String maskedDestination,
                                       @NotNull UUID proposedById) {
    }

    public record ExecutePayoutRequest(@NotBlank String executionReference) {
    }

    public record ConfirmPayoutRequest(boolean succeeded, String providerReceipt, String failureReason) {
    }
}