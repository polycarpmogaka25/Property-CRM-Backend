package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.entity.entity.DepositSettlement;
import com.projectx.projectx1.dto.entity.entity.PayoutAttempt;
import com.projectx.projectx1.dto.entity.entity.RefundObligation;
import com.projectx.projectx1.dto.repo.DepositSettlementRepository;
import com.projectx.projectx1.dto.repo.PayoutAttemptRepository;
import com.projectx.projectx1.dto.repo.RefundObligationRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SettlementAndPayoutControllerTest {

    private DepositSettlementRepository settlements;
    private RefundObligationRepository obligations;
    private PayoutAttemptRepository payouts;
    private UnitRepository units;
    private AuthorityService authority;
    private AuditService audit;
    private SettlementAndPayoutController controller;

    @BeforeEach
    void setUp() {
        settlements = mock(DepositSettlementRepository.class);
        obligations = mock(RefundObligationRepository.class);
        payouts = mock(PayoutAttemptRepository.class);
        units = mock(UnitRepository.class);
        authority = mock(AuthorityService.class);
        audit = mock(AuditService.class);
        controller = new SettlementAndPayoutController(settlements, obligations, payouts, units, authority, audit);
    }

    private Unit readyUnit() {
        var landlord = Landlord.builder().id(UUID.randomUUID()).taxPin("A123456789B").payoutAccount("ACC-1").build();
        var property = mock(Property.class);
        when(property.getLandlord()).thenReturn(landlord);
        var unit = mock(Unit.class);
        when(unit.getProperty()).thenReturn(property);
        return unit;
    }

    @Test
    void approveRefundValidatesBalanceAndReservesFunds() {
        var actorId = UUID.randomUUID();
        var proposerId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var settlement = DepositSettlement.builder()
                .id(UUID.randomUUID()).unitId(unitId).propertyId(UUID.randomUUID()).tenantId(UUID.randomUUID())
                .depositHeldMinor(100_000L).reservedForPayoutMinor(0).refundedPaidMinor(0).build();
        var unit = readyUnit();
        var jwt = mock(Jwt.class);

        when(authority.userId(jwt)).thenReturn(actorId);
        when(authority.role(jwt)).thenReturn(UserRole.LANDLORD);
        when(settlements.findById(settlement.getId())).thenReturn(Optional.of(settlement));
        when(units.findById(unitId)).thenReturn(Optional.of(unit));
        when(authority.hasPropertyAccess(actorId, UserRole.LANDLORD, unit.getProperty())).thenReturn(true);
        when(authority.canApproveAmount(eq(actorId), eq(UserRole.LANDLORD), eq(unit.getProperty()), anyLong(), eq(proposerId))).thenReturn(true);
        when(obligations.save(any(RefundObligation.class))).thenAnswer(inv -> {
            RefundObligation ob = inv.getArgument(0);
            ob.setId(UUID.randomUUID());
            return ob;
        });

        var tooMuch = controller.approveRefund(settlement.getId(),
                new SettlementAndPayoutController.ApproveRefundRequest(30_000L, 0L, 80_000L, "2547****123", proposerId), jwt);
        assertEquals(409, tooMuch.getStatusCode().value());

        var ok = controller.approveRefund(settlement.getId(),
                new SettlementAndPayoutController.ApproveRefundRequest(30_000L, 0L, 70_000L, "2547****123", proposerId), jwt);
        assertEquals(201, ok.getStatusCode().value());
        assertEquals("PAYOUT_DUE", settlement.getStatus());
        assertEquals(70_000L, settlement.getReservedForPayoutMinor());
    }

    @Test
    void executePayoutBlocksSameApproverAndDuplicateReference() {
        var approverId = UUID.randomUUID();
        var executorId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var settlement = DepositSettlement.builder().id(UUID.randomUUID()).unitId(unitId).build();
        var ob = RefundObligation.builder().id(UUID.randomUUID()).settlementId(settlement.getId())
                .propertyId(UUID.randomUUID()).approvedBy(approverId).status("APPROVED").amountMinor(50_000L).build();
        var unit = readyUnit();
        var jwt = mock(Jwt.class);

        when(obligations.findById(ob.getId())).thenReturn(Optional.of(ob));
        when(settlements.findById(settlement.getId())).thenReturn(Optional.of(settlement));
        when(units.findById(unitId)).thenReturn(Optional.of(unit));
        when(authority.role(jwt)).thenReturn(UserRole.ADMIN);

        when(authority.userId(jwt)).thenReturn(approverId);
        assertEquals(409, controller.executePayout(ob.getId(), new SettlementAndPayoutController.ExecutePayoutRequest("REF-1"), jwt).getStatusCode().value());

        when(authority.userId(jwt)).thenReturn(executorId);
        when(payouts.existsByExecutionReference("REF-1")).thenReturn(true);
        assertEquals(409, controller.executePayout(ob.getId(), new SettlementAndPayoutController.ExecutePayoutRequest("REF-1"), jwt).getStatusCode().value());

        when(payouts.existsByExecutionReference("REF-2")).thenReturn(false);
        when(payouts.save(any(PayoutAttempt.class))).thenAnswer(inv -> {
            PayoutAttempt p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            return p;
        });
        var accepted = controller.executePayout(ob.getId(), new SettlementAndPayoutController.ExecutePayoutRequest("REF-2"), jwt);
        assertEquals(202, accepted.getStatusCode().value());
        assertEquals("PAYOUT_PENDING", ob.getStatus());
    }

    @Test
    void confirmPayoutSettlesOnSuccessAndReopensOnFailure() {
        var settlement = DepositSettlement.builder().id(UUID.randomUUID())
                .depositHeldMinor(100_000L).approvedDeductionsMinor(20_000L).disputedAmountMinor(0)
                .reservedForPayoutMinor(80_000L).refundedPaidMinor(0).status("PAYOUT_DUE").build();
        var ob = RefundObligation.builder().id(UUID.randomUUID()).settlementId(settlement.getId())
                .propertyId(UUID.randomUUID()).amountMinor(80_000L).status("PAYOUT_PENDING").build();
        var attempt = PayoutAttempt.builder().id(UUID.randomUUID()).obligationId(ob.getId()).status("PENDING").build();
        var jwt = mock(Jwt.class);

        when(payouts.findById(attempt.getId())).thenReturn(Optional.of(attempt));
        when(obligations.findById(ob.getId())).thenReturn(Optional.of(ob));
        when(settlements.findById(settlement.getId())).thenReturn(Optional.of(settlement));
        when(authority.userId(jwt)).thenReturn(UUID.randomUUID());
        when(authority.role(jwt)).thenReturn(UserRole.ADMIN);

        var failed = controller.confirmPayout(attempt.getId(), new SettlementAndPayoutController.ConfirmPayoutRequest(false, null, "Bank timeout"), jwt);
        assertEquals(200, failed.getStatusCode().value());
        assertEquals("FAILED", attempt.getStatus());
        assertEquals("APPROVED", ob.getStatus());

        var succeeded = controller.confirmPayout(attempt.getId(), new SettlementAndPayoutController.ConfirmPayoutRequest(true, "MPESA-OK", null), jwt);
        assertEquals(200, succeeded.getStatusCode().value());
        assertEquals("COMPLETED", attempt.getStatus());
        assertEquals("PAID", ob.getStatus());
        assertEquals("SETTLED", ((Map<?, ?>) succeeded.getBody()).get("settlementStatus"));
    }
}
