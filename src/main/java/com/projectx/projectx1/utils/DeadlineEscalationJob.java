package com.projectx.projectx1.utils;

import com.projectx.projectx1.config.DeadlinePolicy;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.LeaseStatus;
import com.projectx.projectx1.dto.ViewingStatus;
import com.projectx.projectx1.dto.entity.entity.ReconciliationCase;
import com.projectx.projectx1.dto.repo.*;
import com.projectx.projectx1.service.AuditService;
import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

/**
 * Scheduled job that expires overdue viewings, holds, and unsigned lease offers, and escalates timed-out payments to reconciliation.
 */
@Component
@RequiredArgsConstructor
class DeadlineEscalationJob {

    private final ViewingAppointmentRepository viewings;

    private final UnitHoldRepository holds;

    private final LeaseRepository leases;

    private final UnitRepository units;

    private final PaymentAttemptRepository attempts;

    private final ReconciliationCaseRepository reconCases;

    private final AuditService audit;


    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void sweepDeadlines() {
        Instant now = Instant.now();

        //  Expire unconfirmed viewings past confirmationDeadline
        var expiredViewings = viewings.findByStatusAndConfirmationDeadlineBefore(
                ViewingStatus.PENDING, now);
        for (var v : expiredViewings) {
            v.setStatus(ViewingStatus.EXPIRED);
        }
        if (!expiredViewings.isEmpty()) {
            viewings.saveAll(expiredViewings);
            for (var v : expiredViewings) {
                audit.record("VIEWING", v.getId(), "PENDING", "EXPIRED", null, null,
                        v.getProperty().getId(), "Auto-expired", v.getVersion());
            }
        }

        // Release expired unpaid holds without touching occupied units
        for (var h : holds.findByStatusInAndExpiresAtBefore(Set.of("ACTIVE", "AWAITING_PAYMENT"), now)) {
            if (attempts.existsByUnitIdAndTenantIdAndStatusIn(
                    h.getUnitId(), h.getTenantId(), Set.of("INITIATED", "PENDING", "VERIFYING"))) {
                continue;
            }
            if (leases.existsByUnitIdAndTenantIdAndStatusAndSignedOfferAtIsNotNull(
                    h.getUnitId(), h.getTenantId(), LeaseStatus.AWAITING_START)) {
                continue;
            }
            h.setStatus("EXPIRED");
            h.setReleaseReason("Hold expired");
            holds.save(h);
            units.findByIdForUpdate(h.getUnitId()).ifPresent(u -> {
                if (u.getStatus() == UnitStatus.RESERVED && Objects.equals(u.getReservedByTenantId(), h.getTenantId())) {
                    u.setStatus(UnitStatus.AVAILABLE);
                    u.setReservedByTenantId(null);
                    u.setReservedUntil(null);
                    units.save(u);
                }
            });
            audit.record("UNIT_HOLD", h.getId(), "ACTIVE", "EXPIRED", null, null, h.getPropertyId(), "Expired hold released", h.getVersion());
        }

        for (var lease : leases.findByStatusAndOfferExpiresAtBeforeAndSignedOfferAtIsNull(
                LeaseStatus.AWAITING_START, now)) {
            lease.setStatus(LeaseStatus.CANCELLED);
            leases.save(lease);
            audit.record("LEASE", lease.getId(), LeaseStatus.AWAITING_START.name(),
                    LeaseStatus.CANCELLED.name(), null, null, lease.getPropertyId(),
                    "Unsigned offer expired", lease.getVersion());
        }

        // Escalate uncertain M-Pesa attempts > 15 minutes into Reconciliation (never infer failure)
        Instant reconCutoff = now.minus(DeadlinePolicy.PAYMENT_RECONCILE_AFTER);
        for (var p : attempts.findByStatusAndCreatedAtBefore("PENDING", reconCutoff)) {
            p.setStatus("TRANSFERRED_TO_RECONCILIATION");
            attempts.save(p);
            reconCases.save(ReconciliationCase.builder()
                    .paymentAttemptId(p.getId()).propertyId(p.getPropertyId())
                    .checkoutRequestId(p.getCheckoutRequestId()).amountMinor(p.getAmountMinor())
                    .issueType("TIMEOUT_NEEDS_CHECK").status("OPEN")
                    .dueAt(now.plus(Duration.ofHours(8))).createdAt(now).build());
            audit.record("PAYMENT_ATTEMPT", p.getId(), "PENDING", "TRANSFERRED_TO_RECONCILIATION", null, null, p.getPropertyId(), "15m SLA breach", p.getVersion());
        }
    }
}