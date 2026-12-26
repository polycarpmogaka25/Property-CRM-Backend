package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.ApprovalMode;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Agent;
import com.projectx.projectx1.dto.entity.Caretaker;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.entity.AuditEvent;
import com.projectx.projectx1.dto.entity.entity.StaffAssignment;
import com.projectx.projectx1.dto.repo.AuditEventRepository;
import com.projectx.projectx1.dto.repo.StaffAssignmentRepository;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link AuditService} event recording and {@link AuthorityService} access checks.
 */
class AuditAndAuthorityTest {

    @Test
    void auditServiceRecordsStateChangeAndCorrelationId() {
        AuditEventRepository repo = mock(AuditEventRepository.class);
        AuditService service = new AuditService(repo);
        UUID recordId = UUID.randomUUID();
        UUID actorId = UUID.randomUUID();
        UUID propertyId = UUID.randomUUID();

        service.recordChange("LEASE", recordId, "SIGN", "DRAFT", "SIGNED",
                "{ }", "{ \"status\":\"SIGNED\" }", actorId, UserRole.TENANT,
                propertyId, "Lease signed", 3L);

        verify(repo).save(argThat(event ->
                event.getRecordType().equals("LEASE")
                        && event.getRecordId().equals(recordId)
                        && event.getAction().equals("SIGN")
                        && event.getPriorState().equals("DRAFT")
                        && event.getNewState().equals("SIGNED")
                        && event.getActorId().equals(actorId)
                        && event.getActorRole() == UserRole.TENANT
                        && event.getPropertyId().equals(propertyId)
                        && event.getRecordVersion() == 3L
                        && event.getOccurredAtUtc() != null
                        && event.getCorrelationId() != null));
    }

    @Test
    void auditServiceRecordUsesNoActionAndNoJson() {
        AuditEventRepository repo = mock(AuditEventRepository.class);
        AuditService service = new AuditService(repo);

        service.record("VIEWING", UUID.randomUUID(), "PENDING", "EXPIRED",
                null, null, UUID.randomUUID(), "deadline", 1L);

        verify(repo).save(argThat(event ->
                event.getAction() == null
                        && event.getBeforeJson() == null
                        && event.getAfterJson() == null));
    }

    @Test
    void authorityReadsJwtAndRecognizesAdminAuthentication() {
        StaffAssignmentRepository repo = mock(StaffAssignmentRepository.class);
        AuthorityService authority = new AuthorityService(repo);
        UUID userId = UUID.randomUUID();
        Jwt jwt = mock(Jwt.class);
        when(jwt.getSubject()).thenReturn(userId.toString());
        when(jwt.getClaimAsStringList("roles")).thenReturn(List.of("LANDLORD"));

        assertEquals(userId, authority.userId(jwt));
        assertEquals(UserRole.LANDLORD, authority.role(jwt));

        var auth = new UsernamePasswordAuthenticationToken("admin", "n/a",
                List.of(new SimpleGrantedAuthority("ROLE_ADMIN")));
        assertTrue(authority.isAdmin(auth));
        assertFalse(authority.isAdmin(null));
    }

    @Test
    void authorityChecksPropertyAccessAndViewingApproval() {
        StaffAssignmentRepository repo = mock(StaffAssignmentRepository.class);
        AuthorityService authority = new AuthorityService(repo);
        UUID landlordId = UUID.randomUUID();
        UUID agentId = UUID.randomUUID();
        UUID caretakerId = UUID.randomUUID();
        UUID propertyId = UUID.randomUUID();
        Landlord landlord = Landlord.builder().id(landlordId).build();
        Agent agent = Agent.builder().id(agentId).build();
        Caretaker caretaker = Caretaker.builder().id(caretakerId).build();
        Property property = Property.builder()
                .id(propertyId).landlord(landlord).agent(agent).caretaker(caretaker).build();

        assertTrue(authority.hasPropertyAccess(landlordId, UserRole.LANDLORD, property));
        assertTrue(authority.hasPropertyAccess(agentId, UserRole.AGENT, property));
        assertTrue(authority.hasPropertyAccess(caretakerId, UserRole.CARETAKER, property));
        assertTrue(authority.hasPropertyAccess(UUID.randomUUID(), UserRole.ADMIN, property));
        assertFalse(authority.hasPropertyAccess(UUID.randomUUID(), UserRole.TENANT, property));
        assertTrue(authority.canApproveViewing(landlordId, UserRole.LANDLORD, property));
        assertTrue(authority.canApproveViewing(agentId, UserRole.AGENT, property));
        assertTrue(authority.canApproveViewing(caretakerId, UserRole.CARETAKER, property));
        assertFalse(authority.canApproveViewing(UUID.randomUUID(), UserRole.TENANT, property));
    }

    @Test
    void activeAssignmentRequiresFutureExpiry() {
        StaffAssignmentRepository repo = mock(StaffAssignmentRepository.class);
        AuthorityService authority = new AuthorityService(repo);
        UUID actorId = UUID.randomUUID();
        UUID propertyId = UUID.randomUUID();

        when(repo.findFirstByUserIdAndPropertyIdAndActiveTrue(actorId, propertyId))
                .thenReturn(Optional.of(StaffAssignment.builder()
                        .expiresAt(Instant.now().plusSeconds(3600)).build()));

        assertTrue(authority.hasActiveAssignment(actorId, propertyId));

        when(repo.findFirstByUserIdAndPropertyIdAndActiveTrue(actorId, propertyId))
                .thenReturn(Optional.of(StaffAssignment.builder()
                        .expiresAt(Instant.now().minusSeconds(1)).build()));
        assertFalse(authority.hasActiveAssignment(actorId, propertyId));
    }

    @Test
    void amountApprovalHonorsSelfApprovalAndFinancialLimits() {
        StaffAssignmentRepository repo = mock(StaffAssignmentRepository.class);
        AuthorityService authority = new AuthorityService(repo);
        UUID actorId = UUID.randomUUID();
        UUID initiatorId = UUID.randomUUID();
        UUID propertyId = UUID.randomUUID();
        Property property = Property.builder()
                .id(propertyId)
                .landlord(null)
                .approvalMode(ApprovalMode.AGENCY_THRESHOLD)
                .routineApprovalCapMinor(10_000L)
                .build();

        assertFalse(authority.canApproveAmount(actorId, UserRole.ADMIN, property, 500, actorId));
        assertTrue(authority.canApproveAmount(actorId, UserRole.ADMIN, property, 500, initiatorId));

        when(repo.findFirstByUserIdAndPropertyIdAndActiveTrue(actorId, propertyId))
                .thenReturn(Optional.of(StaffAssignment.builder()
                        .expiresAt(Instant.now().plusSeconds(3600))
                        .financialAuthority(true)
                        .approvalLimitMinor(20_000L)
                        .build()));
        assertTrue(authority.canApproveAmount(actorId, UserRole.CARETAKER, property, 15_000, initiatorId));
    }

    @Test
    void departureAndIndependentActionRulesAreEnforced() {
        StaffAssignmentRepository repo = mock(StaffAssignmentRepository.class);
        AuthorityService authority = new AuthorityService(repo);
        UUID actorId = UUID.randomUUID();
        UUID originalId = UUID.randomUUID();
        UUID propertyId = UUID.randomUUID();
        Property property = Property.builder().id(propertyId).build();

        assertFalse(authority.canActIndependently(actorId, originalId, property));
        assertTrue(authority.canActIndependently(actorId, UserRole.ADMIN, originalId, property));

        when(repo.findFirstByUserIdAndPropertyIdAndActiveTrue(actorId, propertyId))
                .thenReturn(Optional.of(StaffAssignment.builder()
                        .expiresAt(Instant.now().plusSeconds(3600))
                        .canCompleteDeparture(true)
                        .build()));
        assertTrue(authority.canCompleteDeparture(actorId, UserRole.CARETAKER, property));
    }
}
