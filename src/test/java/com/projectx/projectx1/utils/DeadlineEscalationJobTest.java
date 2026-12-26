package com.projectx.projectx1.utils;

import com.projectx.projectx1.dto.LeaseStatus;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.ViewingStatus;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.entity.ViewingAppointment;
import com.projectx.projectx1.dto.entity.entity.Lease;
import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import com.projectx.projectx1.dto.entity.entity.ReconciliationCase;
import com.projectx.projectx1.dto.entity.entity.UnitHold;
import com.projectx.projectx1.dto.repo.*;
import com.projectx.projectx1.service.AuditService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class DeadlineEscalationJobTest {

    private ViewingAppointmentRepository viewings;
    private UnitHoldRepository holds;
    private LeaseRepository leases;
    private UnitRepository units;
    private PaymentAttemptRepository attempts;
    private ReconciliationCaseRepository reconCases;
    private AuditService audit;
    private DeadlineEscalationJob job;

    @BeforeEach
    void setUp() {
        viewings = mock(ViewingAppointmentRepository.class);
        holds = mock(UnitHoldRepository.class);
        leases = mock(LeaseRepository.class);
        units = mock(UnitRepository.class);
        attempts = mock(PaymentAttemptRepository.class);
        reconCases = mock(ReconciliationCaseRepository.class);
        audit = mock(AuditService.class);
        job = new DeadlineEscalationJob(viewings, holds, leases, units, attempts, reconCases, audit);
    }

    @Test
    void sweepExpiresViewingsReleasesHoldsCancelsOffersAndEscalatesPayments() {
        var property = mock(Property.class);
        when(property.getId()).thenReturn(UUID.randomUUID());

        var viewing = mock(ViewingAppointment.class);
        when(viewing.getId()).thenReturn(UUID.randomUUID());
        when(viewing.getProperty()).thenReturn(property);
        when(viewings.findByStatusAndConfirmationDeadlineBefore(eq(ViewingStatus.PENDING), any()))
                .thenReturn(List.of(viewing));

        var tenantId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var hold = UnitHold.builder().id(UUID.randomUUID()).unitId(unitId).tenantId(tenantId)
                .propertyId(property.getId()).status("ACTIVE").build();
        when(holds.findByStatusInAndExpiresAtBefore(any(), any())).thenReturn(List.of(hold));
        when(attempts.existsByUnitIdAndTenantIdAndStatusIn(eq(unitId), eq(tenantId), any())).thenReturn(false);
        when(leases.existsByUnitIdAndTenantIdAndStatusAndSignedOfferAtIsNotNull(unitId, tenantId, LeaseStatus.AWAITING_START))
                .thenReturn(false);

        var unit = mock(Unit.class);
        when(units.findByIdForUpdate(unitId)).thenReturn(Optional.of(unit));
        when(unit.getStatus()).thenReturn(UnitStatus.RESERVED);
        when(unit.getReservedByTenantId()).thenReturn(tenantId);

        var lease = Lease.builder().id(UUID.randomUUID()).propertyId(property.getId()).status(LeaseStatus.AWAITING_START).build();
        when(leases.findByStatusAndOfferExpiresAtBeforeAndSignedOfferAtIsNull(eq(LeaseStatus.AWAITING_START), any()))
                .thenReturn(List.of(lease));

        var payment = PaymentAttempt.builder().id(UUID.randomUUID()).propertyId(property.getId())
                .checkoutRequestId("ws_CO_timeout").amountMinor(10_000L).status("PENDING").build();
        when(attempts.findByStatusAndCreatedAtBefore(eq("PENDING"), any())).thenReturn(List.of(payment));

        job.sweepDeadlines();

        verify(viewing).setStatus(ViewingStatus.EXPIRED);
        assertEquals("EXPIRED", hold.getStatus());
        verify(unit).setStatus(UnitStatus.AVAILABLE);
        assertEquals(LeaseStatus.CANCELLED, lease.getStatus());
        assertEquals("TRANSFERRED_TO_RECONCILIATION", payment.getStatus());
        verify(reconCases).save(argThat((ReconciliationCase rc) -> "TIMEOUT_NEEDS_CHECK".equals(rc.getIssueType())));
        verify(audit, times(4)).record(any(), any(), any(), any(), isNull(), isNull(), eq(property.getId()), any(), any());
    }

    @Test
    void sweepSkipsExpiredHoldWhenActivePaymentExists() {
        var unitId = UUID.randomUUID();
        var tenantId = UUID.randomUUID();
        var hold = UnitHold.builder().id(UUID.randomUUID()).unitId(unitId).tenantId(tenantId).status("ACTIVE").build();
        when(viewings.findByStatusAndConfirmationDeadlineBefore(any(), any())).thenReturn(List.of());
        when(holds.findByStatusInAndExpiresAtBefore(any(), any())).thenReturn(List.of(hold));
        when(attempts.existsByUnitIdAndTenantIdAndStatusIn(eq(unitId), eq(tenantId), any())).thenReturn(true);
        when(leases.findByStatusAndOfferExpiresAtBeforeAndSignedOfferAtIsNull(any(), any())).thenReturn(List.of());
        when(attempts.findByStatusAndCreatedAtBefore(any(), any())).thenReturn(List.of());

        job.sweepDeadlines();

        assertEquals("ACTIVE", hold.getStatus());
        verifyNoInteractions(units, reconCases, audit);
    }
}
