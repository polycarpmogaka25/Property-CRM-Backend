package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.ReconciliationCaseRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * Unit tests for provider result posting and reconciliation in {@link PaymentPostingService}.
 */
class PaymentPostingServiceTest {

    private PaymentAttemptRepository attempts;
    private ReconciliationCaseRepository reconCases;
    private UnitRepository units;
    private AuditService audit;
    private ApplicationEventPublisher eventPublisher;
    private PaymentPostingService service;

    @BeforeEach
    void setUp() {
        attempts = mock(PaymentAttemptRepository.class);
        reconCases = mock(ReconciliationCaseRepository.class);
        units = mock(UnitRepository.class);
        audit = mock(AuditService.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        service = new PaymentPostingService(attempts, reconCases, units, audit, eventPublisher);
    }

    private PaymentAttempt attempt(String status) {
        UUID tenantId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        UUID propertyId = UUID.randomUUID();
        PaymentAttempt attempt = PaymentAttempt.builder()
                .id(UUID.randomUUID())
                .tenantId(tenantId)
                .unitId(unitId)
                .propertyId(propertyId)
                .purpose("MONTHLY_RENT")
                .amountMinor(12_500L)
                .status(status)
                .checkoutRequestId("checkout-1")
                .version(1L)
                .build();
        return attempt;
    }

    @Test
    void unknownCheckoutCreatesReconWithoutAudit() {
        when(attempts.findByCheckoutRequestIdForUpdate("missing")).thenReturn(Optional.empty());

        service.applyProviderResult("missing", 0, "Success", "REC1", 12_500L, "CALLBACK");

        verify(reconCases).save(argThat(caseEntity ->
                "UNKNOWN_CHECKOUT".equals(caseEntity.getIssueType())
                        && "missing".equals(caseEntity.getCheckoutRequestId())));
        verifyNoInteractions(audit);
    }

    @Test
    void completedReplayIsIdempotent() {
        PaymentAttempt attempt = attempt("COMPLETED");
        when(attempts.findByCheckoutRequestIdForUpdate("checkout-1")).thenReturn(Optional.of(attempt));

        service.applyProviderResult("checkout-1", 0, "Success", "REC1", 12_500L, "CALLBACK");

        verify(attempts, never()).save(any());
        verifyNoInteractions(reconCases, audit);
    }

    @Test
    void failedProviderResultUpdatesAttemptAndAudits() {
        PaymentAttempt attempt = attempt("PENDING");
        when(attempts.findByCheckoutRequestIdForUpdate("checkout-1")).thenReturn(Optional.of(attempt));

        service.applyProviderResult("checkout-1", 1032, "Cancelled", null, null, "CALLBACK");

        assertEquals("FAILED", attempt.getStatus());
        assertEquals("Cancelled", attempt.getProviderDesc());
        verify(attempts).save(attempt);
        verify(audit).record(eq("PAYMENT_ATTEMPT"), eq(attempt.getId()),
                eq("PENDING"), eq("FAILED"), isNull(), isNull(),
                eq(attempt.getPropertyId()), contains("Cancelled"), eq(1L));
    }

    @Test
    void missingReceiptQuarantinesAttempt() {
        PaymentAttempt attempt = attempt("PENDING");
        when(attempts.findByCheckoutRequestIdForUpdate("checkout-1")).thenReturn(Optional.of(attempt));

        service.applyProviderResult("checkout-1", 0, "Success", " ", 12_500L, "CALLBACK");

        assertEquals("TRANSFERRED_TO_RECONCILIATION", attempt.getStatus());
        verify(reconCases).save(argThat(caseEntity ->
                "MISSING_RECEIPT".equals(caseEntity.getIssueType())));
    }

    @Test
    void amountMismatchQuarantinesAttempt() {
        PaymentAttempt attempt = attempt("PENDING");
        when(attempts.findByCheckoutRequestIdForUpdate("checkout-1")).thenReturn(Optional.of(attempt));

        service.applyProviderResult("checkout-1", 0, "Success", "REC1", 10_000L, "CALLBACK");

        assertEquals("TRANSFERRED_TO_RECONCILIATION", attempt.getStatus());
        verify(reconCases).save(argThat(caseEntity ->
                "AMOUNT_MISMATCH".equals(caseEntity.getIssueType())));
    }

    @Test
    void successfulMonthlyRentPostsOnce() {
        PaymentAttempt attempt = attempt("PENDING");
        when(attempts.findByCheckoutRequestIdForUpdate("checkout-1")).thenReturn(Optional.of(attempt));
        when(attempts.findByMpesaReceiptNumber("REC1")).thenReturn(Optional.empty());

        service.applyProviderResult("checkout-1", 0, "Success", "REC1", 12_500L, "CALLBACK");

        assertEquals("COMPLETED", attempt.getStatus());
        assertEquals("REC1", attempt.getMpesaReceiptNumber());
        assertEquals("Success", attempt.getProviderDesc());
        verify(attempts).save(attempt);
        verify(audit).record(eq("PAYMENT_ATTEMPT"), eq(attempt.getId()),
                eq("PENDING"), eq("COMPLETED"), eq(attempt.getTenantId()),
                isNull(), eq(attempt.getPropertyId()), contains("receipt=REC1"), eq(1L));
        verify(eventPublisher).publishEvent((Object) argThat((Object event) ->
                event instanceof PaymentCompletedEvent pce
                        && attempt.getId().equals(pce.paymentAttemptId())
                        && pce.transactionTime() != null));
    }

    @Test
    void successfulPaymentPreservesProviderTransactionTime() {
        PaymentAttempt attempt = attempt("PENDING");
        Instant txTime = Instant.parse("2026-12-26T14:15:30Z");
        when(attempts.findByCheckoutRequestIdForUpdate("checkout-1")).thenReturn(Optional.of(attempt));
        when(attempts.findByMpesaReceiptNumber("REC2")).thenReturn(Optional.empty());

        service.applyProviderResult("checkout-1", 0, "Success", "REC2", 12_500L, "CALLBACK", txTime);

        assertEquals(txTime, attempt.getTransactionTime());
        verify(eventPublisher).publishEvent(new PaymentCompletedEvent(attempt.getId(), txTime));
    }

    @Test
    void duplicateReceiptQuarantinesAttempt() {
        PaymentAttempt attempt = attempt("PENDING");
        PaymentAttempt other = attempt("COMPLETED");
        when(attempts.findByCheckoutRequestIdForUpdate("checkout-1")).thenReturn(Optional.of(attempt));
        when(attempts.findByMpesaReceiptNumber("REC1")).thenReturn(Optional.of(other));

        service.applyProviderResult("checkout-1", 0, "Success", "REC1", 12_500L, "CALLBACK");

        verify(reconCases).save(argThat(caseEntity ->
                "DUPLICATE_RECEIPT".equals(caseEntity.getIssueType())));
    }

    @Test
    void moveInPaymentRequiresMatchingReservedUnit() {
        PaymentAttempt attempt = attempt("PENDING");
        attempt.setPurpose("MOVE_IN_DEPOSIT");
        Unit unit = mock(Unit.class);
        when(attempts.findByCheckoutRequestIdForUpdate("checkout-1")).thenReturn(Optional.of(attempt));
        when(attempts.findByMpesaReceiptNumber("REC1")).thenReturn(Optional.empty());
        when(units.findByIdForUpdate(attempt.getUnitId())).thenReturn(Optional.of(unit));
        when(unit.getStatus()).thenReturn(UnitStatus.AVAILABLE);

        service.applyProviderResult("checkout-1", 0, "Success", "REC1", 12_500L, "CALLBACK");

        assertEquals("TRANSFERRED_TO_RECONCILIATION", attempt.getStatus());
        verify(reconCases).save(argThat(caseEntity ->
                "LATE_AFTER_RELEASE".equals(caseEntity.getIssueType())));
    }
}
