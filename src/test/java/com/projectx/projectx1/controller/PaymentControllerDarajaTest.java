package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import com.projectx.projectx1.utils.Daraja;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for Daraja payment initiation in {@link PaymentController}.
 */
class PaymentControllerDarajaTest {

    @Test
    void initiateSendsWholeShillingAmountAndPersistsDarajaCheckoutId() {
        var attempts = mock(PaymentAttemptRepository.class);
        var units = mock(UnitRepository.class);
        var authority = mock(AuthorityService.class);
        var audit = mock(AuditService.class);
        var daraja = mock(Daraja.class);
        var transactionManager = mock(PlatformTransactionManager.class);
        var eventPublisher = mock(ApplicationEventPublisher.class);
        when(transactionManager.getTransaction(any())).thenReturn(mock(TransactionStatus.class));
        var controller = new PaymentController(attempts, units, authority, audit, daraja, transactionManager, eventPublisher);
        var storedAttempt = new AtomicReference<PaymentAttempt>();

        var tenantId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var propertyId = UUID.randomUUID();
        var paymentId = UUID.randomUUID();
        var jwt = mock(Jwt.class);
        var unit = mock(Unit.class);
        var property = mock(Property.class);

        when(authority.userId(jwt)).thenReturn(tenantId);
        when(authority.role(jwt)).thenReturn(UserRole.TENANT);
        when(attempts.findByIdempotencyKey("request-1")).thenReturn(Optional.empty());
        when(units.findById(unitId)).thenReturn(Optional.of(unit));
        when(unit.getId()).thenReturn(unitId);
        when(unit.getProperty()).thenReturn(property);
        when(unit.getReservedByTenantId()).thenReturn(tenantId);
        when(property.getId()).thenReturn(propertyId);
        when(attempts.saveAndFlush(any(PaymentAttempt.class))).thenAnswer(invocation -> {
            var attempt = invocation.<PaymentAttempt>getArgument(0);
            attempt.setId(paymentId);
            storedAttempt.set(attempt);
            return attempt;
        });
        when(attempts.findById(paymentId)).thenAnswer(_ -> Optional.ofNullable(storedAttempt.get()));
        when(attempts.save(any(PaymentAttempt.class))).thenAnswer(invocation -> invocation.getArgument(0));
        String ref = "PAY" + paymentId.toString().replace("-", "").substring(0, 9);
        when(daraja.push("254712345678", 125, ref))
                .thenReturn(Map.of(
                        "ResponseCode", "0",
                        "ResponseDescription", "Success",
                        "CheckoutRequestID", "ws_CO_provider_id"
                ));

        var result = controller.initiate(
                "request-1",
                new PaymentController.InitiatePaymentRequest(
                        unitId, UUID.randomUUID(), "MONTHLY_RENT", "MPESA", 12_500,
                        "KES", "0712345678", null
                ),
                jwt
        );

        assertEquals(202, result.getStatusCode().value());
        assertEquals("ws_CO_provider_id", ((PaymentAttempt) result.getBody()).getCheckoutRequestId());
        verify(daraja).push("254712345678", 125, ref);
    }
}
