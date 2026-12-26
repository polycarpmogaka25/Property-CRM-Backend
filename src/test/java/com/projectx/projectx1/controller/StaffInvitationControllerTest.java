package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.entity.StaffAssignment;
import com.projectx.projectx1.dto.entity.entity.StaffInvitation;
import com.projectx.projectx1.dto.repo.*;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class StaffInvitationControllerTest {

    private StaffInvitationRepository invitationRepo;
    private StaffAssignmentRepository assignmentRepo;
    private PropertyRepository propertyRepo;
    private UserRepository userRepo;
    private AgentRepository agentRepo;
    private ViewingAppointmentRepository viewingRepo;
    private MaintenanceTicketRepository maintenanceRepo;
    private PasswordEncoder passwordEncoder;
    private AuthorityService authority;
    private AuditService audit;
    private StaffInvitationController controller;

    @BeforeEach
    void setUp() {
        invitationRepo = mock(StaffInvitationRepository.class);
        assignmentRepo = mock(StaffAssignmentRepository.class);
        propertyRepo = mock(PropertyRepository.class);
        userRepo = mock(UserRepository.class);
        agentRepo = mock(AgentRepository.class);
        viewingRepo = mock(ViewingAppointmentRepository.class);
        maintenanceRepo = mock(MaintenanceTicketRepository.class);
        passwordEncoder = mock(PasswordEncoder.class);
        authority = mock(AuthorityService.class);
        audit = mock(AuditService.class);
        controller = new StaffInvitationController(
                invitationRepo, assignmentRepo, propertyRepo, userRepo,
                agentRepo, viewingRepo, maintenanceRepo, passwordEncoder, authority, audit);
    }

    @Test
    void inviteBlocksTenantAndAdminEscalationAndCreatesScopedInvite() {
        var landlordId = UUID.randomUUID();
        var propertyId = UUID.randomUUID();
        var property = Property.builder().id(propertyId).landlord(Landlord.builder().id(landlordId).build()).build();
        var jwt = mock(Jwt.class);

        when(authority.userId(jwt)).thenReturn(landlordId);
        when(authority.role(jwt)).thenReturn(UserRole.LANDLORD);
        when(propertyRepo.findById(propertyId)).thenReturn(Optional.of(property));
        when(authority.hasPropertyAccess(landlordId, UserRole.LANDLORD, property)).thenReturn(true);
        when(invitationRepo.save(any(StaffInvitation.class))).thenAnswer(inv -> {
            StaffInvitation s = inv.getArgument(0);
            s.setId(UUID.randomUUID());
            return s;
        });

        var tenantReq = new StaffInvitationController.InviteRequest("t@x.com", UserRole.TENANT, propertyId,
                0, false, false, Instant.now().plusSeconds(3600), null, null, null, null, null, null, null);
        assertEquals(400, controller.invite(tenantReq, jwt).getStatusCode().value());

        var adminReq = new StaffInvitationController.InviteRequest("a@x.com", UserRole.ADMIN, propertyId,
                0, true, true, Instant.now().plusSeconds(3600), null, null, null, null, null, null, null);
        assertEquals(403, controller.invite(adminReq, jwt).getStatusCode().value());

        var agentReq = new StaffInvitationController.InviteRequest("agent@x.com", UserRole.AGENT, propertyId,
                50_000, true, false, Instant.now().plusSeconds(3600), "Agency", "LIC-9", BigDecimal.valueOf(5),
                null, null, null, null);
        var created = controller.invite(agentReq, jwt);
        assertEquals(201, created.getStatusCode().value());
        assertNotNull(((Map<?, ?>) created.getBody()).get("token"));
    }

    @Test
    void revokeBlocksListedStaffAndSucceedsWhenClear() {
        var landlordId = UUID.randomUUID();
        var agentId = UUID.randomUUID();
        var propertyId = UUID.randomUUID();
        var assignment = StaffAssignment.builder().id(UUID.randomUUID()).userId(agentId)
                .propertyId(propertyId).role(UserRole.AGENT).active(true).build();
        var property = Property.builder().id(propertyId).landlord(Landlord.builder().id(landlordId).build()).build();
        var jwt = mock(Jwt.class);

        when(authority.userId(jwt)).thenReturn(landlordId);
        when(authority.role(jwt)).thenReturn(UserRole.LANDLORD);
        when(assignmentRepo.findById(assignment.getId())).thenReturn(Optional.of(assignment));
        when(propertyRepo.findById(propertyId)).thenReturn(Optional.of(property));
        when(authority.hasPropertyAccess(landlordId, UserRole.LANDLORD, property)).thenReturn(true);

        when(propertyRepo.existsByAgentIdAndListedTrue(agentId)).thenReturn(true);
        assertEquals(409, controller.revoke(assignment.getId(), Map.of("reason", "leaving"), jwt).getStatusCode().value());

        when(propertyRepo.existsByAgentIdAndListedTrue(agentId)).thenReturn(false);
        when(viewingRepo.existsByHostIdAndStatusIn(eq(agentId), any())).thenReturn(false);
        when(viewingRepo.existsByPropertyAgentIdAndStatusIn(eq(agentId), any())).thenReturn(false);
        when(maintenanceRepo.existsByAssignedToAndStatusIn(eq(agentId), eq(List.of("OPEN", "IN_PROGRESS", "RESOLVED")))).thenReturn(false);

        var ok = controller.revoke(assignment.getId(), Map.of("reason", "offboarding"), jwt);
        assertEquals(200, ok.getStatusCode().value());
        assertFalse(assignment.isActive());
        assertEquals(landlordId, assignment.getRevokedBy());
    }
}
