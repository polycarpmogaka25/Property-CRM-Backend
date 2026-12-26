package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.LeaseStatus;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Agent;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.entity.entity.AgentCommissionClaim;
import com.projectx.projectx1.dto.entity.entity.Lease;
import com.projectx.projectx1.dto.entity.entity.UnitHold;
import com.projectx.projectx1.dto.repo.*;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class LeaseWorkflowControllerTest {

    private LeaseRepository leases;
    private UnitRepository units;
    private UnitHoldRepository holds;
    private PaymentAttemptRepository payments;
    private DepositSettlementRepository settlements;
    private AgentCommissionClaimRepository commissions;
    private UserRepository users;
    private AuthorityService authority;
    private AuditService audit;
    private LeaseWorkflowController controller;

    @BeforeEach
    void setUp() {
        leases = mock(LeaseRepository.class);
        units = mock(UnitRepository.class);
        holds = mock(UnitHoldRepository.class);
        payments = mock(PaymentAttemptRepository.class);
        settlements = mock(DepositSettlementRepository.class);
        commissions = mock(AgentCommissionClaimRepository.class);
        users = mock(UserRepository.class);
        authority = mock(AuthorityService.class);
        audit = mock(AuditService.class);
        controller = new LeaseWorkflowController(leases, units, holds, payments, settlements, commissions, users, authority, audit);
    }

    @Test
    void createOfferCreatesLeaseWhenHoldAndReservationMatch() {
        var actorId = UUID.randomUUID();
        var tenantId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var property = mock(Property.class);
        when(property.getId()).thenReturn(UUID.randomUUID());
        var unit = mock(Unit.class);
        when(unit.getId()).thenReturn(unitId);
        when(unit.getProperty()).thenReturn(property);
        when(unit.getStatus()).thenReturn(UnitStatus.RESERVED);
        when(unit.getReservedByTenantId()).thenReturn(tenantId);
        when(unit.getRentMinor()).thenReturn(150_000L);
        when(unit.getDepositMinor()).thenReturn(150_000L);
        when(unit.getCurrency()).thenReturn("KES");
        var hold = UnitHold.builder().unitId(unitId).tenantId(tenantId).expiresAt(Instant.now().plusSeconds(3600)).build();
        var jwt = mock(Jwt.class);

        when(authority.userId(jwt)).thenReturn(actorId);
        when(authority.role(jwt)).thenReturn(UserRole.AGENT);
        when(units.findByIdForUpdate(unitId)).thenReturn(Optional.of(unit));
        when(authority.hasPropertyAccess(actorId, UserRole.AGENT, property)).thenReturn(true);
        when(holds.findFirstByUnitIdAndStatusIn(eq(unitId), any())).thenReturn(Optional.of(hold));
        when(leases.save(any(Lease.class))).thenAnswer(inv -> {
            Lease l = inv.getArgument(0);
            l.setId(UUID.randomUUID());
            return l;
        });

        var res = controller.createOffer(new LeaseWorkflowController.CreateOfferRequest(
                unitId, tenantId, LocalDate.now(), LocalDate.now().plusMonths(12), Instant.now().plusSeconds(7200)), jwt);

        assertEquals(201, res.getStatusCode().value());
        var lease = (Lease) res.getBody();
        assertEquals(LeaseStatus.AWAITING_START, lease.getStatus());
        assertEquals(hold.getExpiresAt(), lease.getOfferExpiresAt());
    }

    @Test
    void activateRequiresClearedInitialChargesAndHandover() {
        var actorId = UUID.randomUUID();
        var tenantId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var property = mock(Property.class);
        var unit = mock(Unit.class);
        when(unit.getProperty()).thenReturn(property);
        var lease = Lease.builder().id(UUID.randomUUID()).unitId(unitId).propertyId(UUID.randomUUID()).tenantId(tenantId)
                .status(LeaseStatus.AWAITING_START).rentMinor(100_000L).depositMinor(100_000L)
                .signedOfferAt(Instant.now()).offerExpiresAt(Instant.now().plusSeconds(3600))
                .handoverStatus("ACCEPTED").build();
        var jwt = mock(Jwt.class);

        when(authority.userId(jwt)).thenReturn(actorId);
        when(authority.role(jwt)).thenReturn(UserRole.LANDLORD);
        when(leases.findById(lease.getId())).thenReturn(Optional.of(lease));
        when(units.findByIdForUpdate(unitId)).thenReturn(Optional.of(unit));
        when(authority.hasPropertyAccess(actorId, UserRole.LANDLORD, property)).thenReturn(true);

        when(payments.sumClearedByUnitTenantAndPurpose(unitId, tenantId, "MOVE_IN_DEPOSIT")).thenReturn(50_000L);
        when(payments.sumClearedByUnitTenantAndPurpose(unitId, tenantId, "MOVE_IN_RENT")).thenReturn(100_000L);
        assertEquals(409, controller.activate(lease.getId(), jwt).getStatusCode().value());

        when(payments.sumClearedByUnitTenantAndPurpose(unitId, tenantId, "MOVE_IN_DEPOSIT")).thenReturn(100_000L);
        when(leases.save(lease)).thenReturn(lease);
        var ok = controller.activate(lease.getId(), jwt);
        assertEquals(200, ok.getStatusCode().value());
        assertEquals(LeaseStatus.ACTIVE, lease.getStatus());
        verify(unit).setStatus(UnitStatus.OCCUPIED);
    }

    @Test
    void claimAndReverseCommissionEnforceLifecycle() {
        var agentId = UUID.randomUUID();
        var landlordId = UUID.randomUUID();
        var tenantId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var agent = Agent.builder().id(agentId).commissionRate(BigDecimal.TEN).build();
        var property = mock(Property.class);
        when(property.getAgent()).thenReturn(agent);
        var unit = mock(Unit.class);
        when(unit.getProperty()).thenReturn(property);
        var lease = Lease.builder().id(UUID.randomUUID()).unitId(unitId).propertyId(UUID.randomUUID()).tenantId(tenantId)
                .status(LeaseStatus.ACTIVE).rentMinor(200_000L).depositMinor(200_000L).build();
        var jwt = mock(Jwt.class);

        when(leases.findById(lease.getId())).thenReturn(Optional.of(lease));
        when(units.findById(unitId)).thenReturn(Optional.of(unit));
        when(users.findById(agentId)).thenReturn(Optional.of(agent));
        when(authority.userId(jwt)).thenReturn(agentId);
        when(authority.role(jwt)).thenReturn(UserRole.AGENT);
        when(payments.sumClearedByUnitTenantAndPurpose(eq(unitId), eq(tenantId), any())).thenReturn(200_000L);
        when(commissions.existsByLeaseIdAndReversalOfIdIsNull(lease.getId())).thenReturn(false);
        when(commissions.save(any(AgentCommissionClaim.class))).thenAnswer(inv -> {
            AgentCommissionClaim c = inv.getArgument(0);
            c.setId(UUID.randomUUID());
            return c;
        });

        var claimed = controller.claimCommission(lease.getId(), jwt);
        assertEquals(201, claimed.getStatusCode().value());
        var claim = (AgentCommissionClaim) claimed.getBody();
        assertEquals(20_000L, claim.getAmountMinor());

        lease.setStatus(LeaseStatus.TERMINATED);
        when(commissions.findById(claim.getId())).thenReturn(Optional.of(claim));
        when(commissions.existsByReversalOfId(claim.getId())).thenReturn(false);
        when(authority.userId(jwt)).thenReturn(landlordId);
        when(authority.role(jwt)).thenReturn(UserRole.LANDLORD);
        when(authority.hasPropertyAccess(landlordId, UserRole.LANDLORD, property)).thenReturn(true);

        var reversed = controller.reverseCommission(claim.getId(), jwt);
        assertEquals(201, reversed.getStatusCode().value());
        assertEquals(-20_000L, ((AgentCommissionClaim) reversed.getBody()).getAmountMinor());
    }
}
