package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.CostBearer;
import com.projectx.projectx1.dto.MaintenanceUrgency;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Caretaker;
import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.entity.entity.MaintenanceTicket;
import com.projectx.projectx1.dto.entity.entity.RepairQuote;
import com.projectx.projectx1.dto.entity.entity.WorkOrder;
import com.projectx.projectx1.dto.repo.MaintenanceTicketRepository;
import com.projectx.projectx1.dto.repo.RepairQuoteRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.WorkOrderRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class MaintenanceWorkflowControllerTest {

    private MaintenanceTicketRepository tickets;
    private WorkOrderRepository workOrders;
    private RepairQuoteRepository quotes;
    private UnitRepository units;
    private AuthorityService authority;
    private AuditService audit;
    private MaintenanceWorkflowController controller;

    @BeforeEach
    void setUp() {
        tickets = mock(MaintenanceTicketRepository.class);
        workOrders = mock(WorkOrderRepository.class);
        quotes = mock(RepairQuoteRepository.class);
        units = mock(UnitRepository.class);
        authority = mock(AuthorityService.class);
        audit = mock(AuditService.class);
        controller = new MaintenanceWorkflowController(tickets, workOrders, quotes, units, authority, audit);
    }

    @Test
    void createRoutesEmergencyTicketToCaretaker() {
        var tenantId = UUID.randomUUID();
        var caretakerId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var caretaker = Caretaker.builder().id(caretakerId).build();
        var property = mock(Property.class);
        when(property.getId()).thenReturn(UUID.randomUUID());
        when(property.getCaretaker()).thenReturn(caretaker);
        var unit = mock(Unit.class);
        when(unit.getId()).thenReturn(unitId);
        when(unit.getStatus()).thenReturn(UnitStatus.OCCUPIED);
        when(unit.getReservedByTenantId()).thenReturn(tenantId);
        when(unit.getProperty()).thenReturn(property);
        var jwt = mock(Jwt.class);

        when(authority.userId(jwt)).thenReturn(tenantId);
        when(authority.role(jwt)).thenReturn(UserRole.TENANT);
        when(units.findById(unitId)).thenReturn(Optional.of(unit));
        when(tickets.save(any(MaintenanceTicket.class))).thenAnswer(inv -> {
            MaintenanceTicket t = inv.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });

        var res = controller.create(new MaintenanceWorkflowController.CreateTicketRequest(
                unitId, "PLUMBING", "EMERGENCY", "Burst pipe", null, "Anytime", CostBearer.LANDLORD, MaintenanceUrgency.EMERGENCY), jwt);

        assertEquals(201, res.getStatusCode().value());
        var ticket = (MaintenanceTicket) res.getBody();
        assertEquals(caretakerId, ticket.getAssignedTo());
        assertEquals("OPEN", ticket.getStatus());
    }

    @Test
    void decideQuoteBlocksExpiredAndMissingTenantConsent() {
        var actorId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var ticket = MaintenanceTicket.builder().id(UUID.randomUUID()).unitId(unitId).propertyId(UUID.randomUUID()).build();
        var property = mock(Property.class);
        var unit = mock(Unit.class);
        when(unit.getProperty()).thenReturn(property);
        var jwt = mock(Jwt.class);

        when(authority.userId(jwt)).thenReturn(actorId);
        when(authority.role(jwt)).thenReturn(UserRole.LANDLORD);
        when(tickets.findById(ticket.getId())).thenReturn(Optional.of(ticket));
        when(units.findById(unitId)).thenReturn(Optional.of(unit));
        when(authority.hasPropertyAccess(actorId, UserRole.LANDLORD, property)).thenReturn(true);
        when(authority.canApproveAmount(eq(actorId), eq(UserRole.LANDLORD), eq(property), anyLong(), any())).thenReturn(true);

        var expired = RepairQuote.builder().id(UUID.randomUUID()).ticketId(ticket.getId()).status("PENDING")
                .validUntil(Instant.now().minusSeconds(60)).build();
        when(quotes.findById(expired.getId())).thenReturn(Optional.of(expired));
        assertEquals(409, controller.decideQuote(expired.getId(), new MaintenanceWorkflowController.QuoteDecisionRequest("APPROVED", "ok"), jwt).getStatusCode().value());
        assertEquals("EXPIRED", expired.getStatus());

        var noConsent = RepairQuote.builder().id(UUID.randomUUID()).ticketId(ticket.getId()).status("PENDING")
                .totalMinor(5_000L).payer("TENANT").tenantConsented(false).validUntil(Instant.now().plusSeconds(3600)).build();
        when(quotes.findById(noConsent.getId())).thenReturn(Optional.of(noConsent));
        assertEquals(409, controller.decideQuote(noConsent.getId(), new MaintenanceWorkflowController.QuoteDecisionRequest("APPROVED", "ok"), jwt).getStatusCode().value());
    }

    @Test
    void verifyRequiresPhysicalVerificationAndReopensOnFailure() {
        var adminId = UUID.randomUUID();
        var caretakerId = UUID.randomUUID();
        var unitId = UUID.randomUUID();
        var ticket = MaintenanceTicket.builder().id(UUID.randomUUID()).unitId(unitId)
                .propertyId(UUID.randomUUID()).assignedTo(caretakerId).status("RESOLVED").build();
        var property = mock(Property.class);
        when(property.getCaretaker()).thenReturn(Caretaker.builder().id(caretakerId).build());
        var unit = mock(Unit.class);
        when(unit.getProperty()).thenReturn(property);
        var jwt = mock(Jwt.class);

        when(authority.userId(jwt)).thenReturn(adminId);
        when(authority.role(jwt)).thenReturn(UserRole.ADMIN);
        when(tickets.findById(ticket.getId())).thenReturn(Optional.of(ticket));
        when(units.findById(unitId)).thenReturn(Optional.of(unit));
        when(authority.hasPropertyAccess(adminId, UserRole.ADMIN, property)).thenReturn(true);

        assertEquals(409, controller.verify(ticket.getId(), new MaintenanceWorkflowController.VerifyRequest(true, "RESOLVED", "ok"), jwt).getStatusCode().value());

        ticket.setPhysicalVerifiedBy(caretakerId);
        when(workOrders.save(any(WorkOrder.class))).thenAnswer(inv -> {
            WorkOrder w = inv.getArgument(0);
            w.setId(UUID.randomUUID());
            return w;
        });
        var failed = controller.verify(ticket.getId(), new MaintenanceWorkflowController.VerifyRequest(false, null, "Still leaking"), jwt);
        assertEquals(200, failed.getStatusCode().value());
        assertEquals("IN_PROGRESS", ticket.getStatus());
        assertNotNull(((Map<?, ?>) failed.getBody()).get("reworkOrderId"));
    }
}
