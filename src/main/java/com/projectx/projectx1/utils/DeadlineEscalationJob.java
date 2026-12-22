package com.projectx.projectx1.utils;

import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.ViewingStatus;
import com.projectx.projectx1.config.DeadlinePolicy;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.ViewingAppointmentRepository;
import com.projectx.projectx1.dto.repo.UnitHoldRepository;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.ReconciliationCaseRepository;
import com.projectx.projectx1.dto.repo.ReconciliationCase;
import com.projectx.projectx1.service.AuditService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
class DeadlineEscalationJob {

    private final ViewingAppointmentRepository viewings;
    private final UnitHoldRepository holds;
    private final UnitRepository units;
    private final PaymentAttemptRepository attempts;
    private final ReconciliationCaseRepository reconCases;
    private final AuditService audit;

    /** Add @EnableScheduling to your main @SpringBootApplication class. */
    @Scheduled(fixedDelay = 60_000)
    @Transactional
    public void sweepDeadlines() {
        Instant now = Instant.now();

        // 1. Expire unconfirmed viewings past confirmationDeadline
        viewings.findAll().stream()
                .filter(v -> v.getStatus() == ViewingStatus.PENDING
                        && v.getConfirmationDeadline() != null
                        && v.getConfirmationDeadline().isBefore(now))
                .forEach(v -> {
                    v.setStatus(ViewingStatus.EXPIRED);
                    viewings.save(v);
                    audit.record("VIEWING", v.getId(), "PENDING", "EXPIRED", null, null, v.getProperty().getId(), "Auto-expired", v.getVersion());
                });

        // 2. Release expired unpaid holds without touching occupied units
        for (var h : holds.findByStatusInAndExpiresAtBefore(Set.of("ACTIVE", "AWAITING_PAYMENT"), now)) {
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

        // 3. Escalate uncertain M-Pesa attempts > 15 minutes into Reconciliation (never infer failure)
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