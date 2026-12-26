package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import com.projectx.projectx1.dto.entity.entity.Receipt;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.ReceiptRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class ReceiptServiceTest {

    private ReceiptRepository receipts;
    private PaymentAttemptRepository payments;
    private UserRepository users;
    private UnitRepository units;
    private AuditService audit;
    private ReceiptService service;

    @BeforeEach
    void setUp() {
        receipts = mock(ReceiptRepository.class);
        payments = mock(PaymentAttemptRepository.class);
        users = mock(UserRepository.class);
        units = mock(UnitRepository.class);
        audit = mock(AuditService.class);
        service = new ReceiptService(receipts, payments, users, units, audit, new ReceiptPdfGenerator());
    }

    @Test
    void issuesReceiptWithFullNameMpesaNumberAndTransactionTime() {
        UUID paymentId = UUID.randomUUID();
        UUID tenantId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        UUID propertyId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        Instant txTime = Instant.parse("2026-12-26T14:15:30Z");

        PaymentAttempt payment = PaymentAttempt.builder()
                .id(paymentId)
                .tenantId(tenantId)
                .unitId(unitId)
                .propertyId(propertyId)
                .invoiceId(invoiceId)
                .idempotencyKey("idem-1")
                .purpose("MONTHLY_RENT")
                .method("MPESA")
                .amountMinor(2_500_000L)
                .currency("KES")
                .phoneMsisdn("254712345678")
                .checkoutRequestId("ws_CO_123")
                .mpesaReceiptNumber("UBC999AAA1")
                .providerDesc("Processed successfully")
                .status("COMPLETED")
                .transactionTime(txTime)
                .paidAt(txTime.plusSeconds(2))
                .build();

        Tenant tenant = mock(Tenant.class);
        when(tenant.getFullName()).thenReturn("Alice Wanjiku");
        when(tenant.getEmail()).thenReturn("alice@example.com");

        Property property = mock(Property.class);
        when(property.getName()).thenReturn("Greenview Estate");
        when(property.getPropertyCode()).thenReturn("GV-01");
        when(property.getLocation()).thenReturn("Westlands");

        Unit unit = mock(Unit.class);
        when(unit.getProperty()).thenReturn(property);
        when(unit.getUnitNumber()).thenReturn("A-04");

        when(receipts.findByPaymentAttemptId(paymentId)).thenReturn(Optional.empty());
        when(payments.findById(paymentId)).thenReturn(Optional.of(payment));
        when(users.findById(tenantId)).thenReturn(Optional.of(tenant));
        when(units.findById(unitId)).thenReturn(Optional.of(unit));
        when(receipts.saveAndFlush(any(Receipt.class))).thenAnswer(inv -> {
            Receipt r = inv.getArgument(0);
            r.setId(UUID.randomUUID());
            return r;
        });

        Receipt issued = service.issueReceiptForPayment(paymentId, null);

        assertNotNull(issued.getId());
        assertTrue(issued.getReceiptNumber().startsWith("RCT-20261226-"));
        assertEquals("Alice Wanjiku", issued.getFullName());
        assertEquals("alice@example.com", issued.getEmail());
        assertEquals("UBC999AAA1", issued.getMpesaReceiptNumber());
        assertEquals(txTime, issued.getTransactionTime());
        assertEquals("Greenview Estate", issued.getPropertyName());
        assertEquals("A-04", issued.getUnitNumber());
        assertEquals("PENDING", issued.getEmailStatus());
        verify(audit).record(eq("RECEIPT"), eq(issued.getId()), isNull(), eq("ISSUED"),
                eq(tenantId), isNull(), eq(propertyId), contains(issued.getReceiptNumber()), any());
    }

    @Test
    void returnsExistingReceiptIdempotently() {
        UUID paymentId = UUID.randomUUID();
        Receipt existing = Receipt.builder().id(UUID.randomUUID()).paymentAttemptId(paymentId).receiptNumber("RCT-1").build();
        when(receipts.findByPaymentAttemptId(paymentId)).thenReturn(Optional.of(existing));

        Receipt result = service.issueReceiptForPayment(paymentId, null);

        assertSame(existing, result);
        verifyNoInteractions(payments, users, units, audit);
    }

    @Test
    void rejectsNonCompletedPayment() {
        UUID paymentId = UUID.randomUUID();
        PaymentAttempt pending = PaymentAttempt.builder().id(paymentId).status("PENDING").build();
        when(receipts.findByPaymentAttemptId(paymentId)).thenReturn(Optional.empty());
        when(payments.findById(paymentId)).thenReturn(Optional.of(pending));

        assertThrows(IllegalStateException.class, () -> service.issueReceiptForPayment(paymentId, null));
    }
}
