package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import com.projectx.projectx1.dto.entity.entity.ReconciliationCase;
import com.projectx.projectx1.dto.repo.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentPostingService {

    private final PaymentAttemptRepository attempts;

    private final ReconciliationCaseRepository reconCases;

    private final UnitRepository units;

    private final AuditService audit;

    @Transactional
    public void applyProviderResult(String checkoutRequestId, int resultCode, String resultDesc,
                                    String receipt, Long reportedAmountMinor, String source) {
        var attemptOpt = attempts.findByCheckoutRequestIdForUpdate(checkoutRequestId);
        if (attemptOpt.isEmpty()) {
            openRecon(null, null, checkoutRequestId, receipt, reportedAmountMinor, "UNKNOWN_CHECKOUT");
            return;
        }

        PaymentAttempt a = attemptOpt.get();
        if ("COMPLETED".equals(a.getStatus())) {
            return; // Idempotent replay
        }

        if (resultCode != 0) {
            if (!"TRANSFERRED_TO_RECONCILIATION".equals(a.getStatus())) {
                String prior = a.getStatus();
                a.setStatus("FAILED");
                a.setProviderDesc(resultDesc);
                attempts.save(a);
                audit.record("PAYMENT_ATTEMPT", a.getId(), prior, "FAILED", null, null, a.getPropertyId(), source + ": " + resultDesc, a.getVersion());
            }
            return;
        }

        // Strict verification on success
        if (receipt == null || receipt.isBlank()) {
            quarantine(a, receipt, reportedAmountMinor, "MISSING_RECEIPT");
            return;
        }
        if (reportedAmountMinor == null || reportedAmountMinor != a.getAmountMinor()) {
            quarantine(a, receipt, reportedAmountMinor, "AMOUNT_MISMATCH");
            return;
        }
        if (attempts.findByMpesaReceiptNumber(receipt).filter(other -> !other.getId().equals(a.getId())).isPresent()) {
            quarantine(a, receipt, reportedAmountMinor, "DUPLICATE_RECEIPT");
            return;
        }
        if ("TRANSFERRED_TO_RECONCILIATION".equals(a.getStatus())) {
            openRecon(a.getId(), a.getPropertyId(), checkoutRequestId, receipt, reportedAmountMinor, "LATE_CALLBACK_RECON");
            return;
        }

        // Check unit assignment safety: never displace another tenant
        var unit = units.findByIdForUpdate(a.getUnitId()).orElse(null);
        boolean moveInPurpose = "MOVE_IN_DEPOSIT".equals(a.getPurpose()) || "MOVE_IN_RENT".equals(a.getPurpose());
        if (moveInPurpose && (unit == null || unit.getStatus() != UnitStatus.RESERVED
                || !Objects.equals(unit.getReservedByTenantId(), a.getTenantId()))) {
            quarantine(a, receipt, reportedAmountMinor, "LATE_AFTER_RELEASE");
            return;
        }

        // Post once
        String prior = a.getStatus();
        a.setMpesaReceiptNumber(receipt);
        a.setStatus("COMPLETED");
        a.setProviderDesc(resultDesc);
        a.setPaidAt(Instant.now());
        attempts.save(a);
        audit.record("PAYMENT_ATTEMPT", a.getId(), prior, "COMPLETED", a.getTenantId(), null, a.getPropertyId(), source + " receipt=" + receipt, a.getVersion());

        if ("MOVE_IN_DEPOSIT".equals(a.getPurpose())) {
            unit.setMoveInChargesCleared(true);
            units.save(unit);
        } else if ("MOVE_IN_RENT".equals(a.getPurpose())) {
            unit.setActiveLeaseRef("LEASE-" + unit.getId());
            units.save(unit);
        }

        // Move-in conversion ONLY when mandatory charges AND verified signed lease exist
        if (moveInPurpose && unit != null && unit.isMoveInChargesCleared() && unit.getActiveLeaseRef() != null) {
            unit.setStatus(UnitStatus.OCCUPIED);
            unit.setReservedUntil(null);
            units.save(unit);
            audit.record("UNIT", unit.getId(), "RESERVED", "OCCUPIED", a.getTenantId(), null, a.getPropertyId(), "Move-in verified", unit.getVersion());
        }
    }

    private void quarantine(PaymentAttempt a, String receipt, Long amountMinor, String issueType) {
        String prior = a.getStatus();
        a.setStatus("TRANSFERRED_TO_RECONCILIATION");
        attempts.save(a);
        openRecon(a.getId(), a.getPropertyId(), a.getCheckoutRequestId(), receipt, amountMinor, issueType);
        audit.record("PAYMENT_ATTEMPT", a.getId(), prior, "TRANSFERRED_TO_RECONCILIATION", null, null, a.getPropertyId(), issueType, a.getVersion());
    }

    private void openRecon(UUID attemptId, UUID propertyId, String checkoutId, String receipt, Long amountMinor, String issue) {
        reconCases.save(ReconciliationCase.builder()
                .paymentAttemptId(attemptId)
                .propertyId(propertyId)
                .checkoutRequestId(checkoutId)
                .receiptNumber(receipt)
                .amountMinor(amountMinor)
                .issueType(issue)
                .status("OPEN")
                .dueAt(Instant.now().plus(Duration.ofHours(8)))
                .createdAt(Instant.now())
                .build());
    }
}