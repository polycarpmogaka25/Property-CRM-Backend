package com.projectx.projectx1.controller;

import com.projectx.projectx1.config.DeadlinePolicy;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.CostBearer;
import com.projectx.projectx1.dto.MaintenanceUrgency;
import com.projectx.projectx1.dto.entity.entity.MaintenanceTicket;
import com.projectx.projectx1.dto.entity.entity.RepairQuote;
import com.projectx.projectx1.dto.entity.entity.WorkOrder;
import com.projectx.projectx1.dto.repo.MaintenanceTicketRepository;
import com.projectx.projectx1.dto.repo.RepairQuoteRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.WorkOrderRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * Orchestrates maintenance ticket creation, work order triage, repair quote submission, and approval workflows.
 */
@RestController
@RequestMapping("/api/maintenance")
@RequiredArgsConstructor
@Tag(name = "Maintenance", description = "T09, C03–C05, AD08, AD09")
public class MaintenanceWorkflowController {

    private final MaintenanceTicketRepository tickets;

    private final WorkOrderRepository workOrders;

    private final RepairQuoteRepository quotes;

    private final UnitRepository units;

    private final AuthorityService authority;

    private final AuditService audit;

    @Operation(summary = "Report a fault on tenant's own OCCUPIED unit (auto-routes Caretaker → Agent → Landlord)")
    @PreAuthorize("hasRole('TENANT')")
    @Transactional
    @PostMapping
    public ResponseEntity<?> create(@Valid @RequestBody CreateTicketRequest req, @AuthenticationPrincipal Jwt jwt) {
        var tenantId = authority.userId(jwt);
        var unit = units.findById(req.unitId()).orElse(null);
        if (unit == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Unit not found."));
        if (unit.getStatus() != UnitStatus.OCCUPIED || !Objects.equals(unit.getReservedByTenantId(), tenantId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "You can only report faults for your OCCUPIED unit."));
        }

        var prop = unit.getProperty();
        var assignee = prop.getCaretaker() != null ? prop.getCaretaker()
                : (prop.getAgent() != null ? prop.getAgent() : prop.getLandlord());
        if (assignee == null)
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "No assigned responder on this property."));

        var prio = req.priority().trim().toUpperCase(Locale.ROOT);
        var due = "EMERGENCY".equals(prio) ? Instant.now().plus(Duration.ofHours(1)) : Instant.now().plus(DeadlinePolicy.REPAIR_ACK_ESCALATION);

        var saved = tickets.save(MaintenanceTicket.builder()
                .unitId(unit.getId()).propertyId(prop.getId()).tenantId(tenantId).assignedTo(assignee.getId())
                .category(req.category().trim()).priority(prio).description(req.description().trim())
                .costBearer((req.costBearer() == null ? CostBearer.LANDLORD : req.costBearer()).name())
                .urgency((req.urgency() == null
                        ? ("EMERGENCY".equals(prio) ? MaintenanceUrgency.EMERGENCY : MaintenanceUrgency.STANDARD)
                        : req.urgency()).name())
                .photoUrls(req.photoUrls()).accessWindow(req.accessWindow())
                .status("OPEN").dueAt(due).createdAt(Instant.now()).build());

        audit.record("MAINTENANCE", saved.getId(), "NEW", "OPEN", tenantId, authority.role(jwt), prop.getId(), prio, saved.getVersion());
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @Operation(summary = "Triage OPEN ticket into a WorkOrder (C03)")
    @PreAuthorize("hasAnyRole('CARETAKER', 'AGENT', 'ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping("/{id}/triage")
    public ResponseEntity<?> triage(@PathVariable UUID id, @AuthenticationPrincipal Jwt jwt) {
        UUID actorId = authority.userId(jwt);
        var t = tickets.findById(id).orElse(null);
        if (t == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Ticket not found."));
        if (!hasPropertyScope(t, jwt)) return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Ticket is outside your property scope."));
        if ("CLOSED".equals(t.getStatus()))
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Ticket is CLOSED."));

        var wo = workOrders.save(WorkOrder.builder().ticketId(t.getId()).technicianId(actorId).status("OPEN").createdAt(Instant.now()).build());
        t.setStatus("IN_PROGRESS");
        tickets.save(t);
        audit.record("MAINTENANCE", t.getId(), "OPEN", "IN_PROGRESS", actorId, authority.role(jwt), t.getPropertyId(), "WorkOrder " + wo.getId(), t.getVersion());
        return ResponseEntity.status(HttpStatus.CREATED).body(wo);
    }

    @Operation(summary = "Submit repair quote for independent approval (C04)")
    @PreAuthorize("hasAnyRole('CARETAKER', 'AGENT')")
    @Transactional
    @PostMapping("/{id}/quotes")
    public ResponseEntity<?> submitQuote(@PathVariable UUID id, @Valid @RequestBody SubmitQuoteRequest req, @AuthenticationPrincipal Jwt jwt) {

        var t = tickets.findById(id).orElse(null);
        if (t == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Ticket not found."));
        if (!hasPropertyScope(t, jwt)) return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Ticket is outside your property scope."));
        if ("CLOSED".equals(t.getStatus()))
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Ticket is CLOSED."));

        var unit = units.findById(t.getUnitId()).orElseThrow();
        var actorId = authority.userId(jwt);
        boolean emergencyFastTrack = "EMERGENCY".equals(t.getUrgency())
                && unit.getProperty().getEmergencySpendCapMinor() != null
                && req.totalMinor() <= unit.getProperty().getEmergencySpendCapMinor();
        var q = quotes.save(RepairQuote.builder()
                .ticketId(id).submittedBy(authority.userId(jwt))
                .supplier(req.supplier()).totalMinor(req.totalMinor())
                .payer(req.payer().toUpperCase(Locale.ROOT)).tenantConsented(req.tenantConsented())
                .validUntil(req.validUntil()).status(emergencyFastTrack ? "APPROVED" : "PENDING")
                .decidedBy(emergencyFastTrack ? actorId : null)
                .decisionReason(emergencyFastTrack ? "Emergency repair fast-tracked within approved cap; notify landlord." : null)
                .build());
        if (emergencyFastTrack) {
            audit.record("REPAIR_QUOTE", q.getId(), "PENDING", "APPROVED", actorId, authority.role(jwt),
                    t.getPropertyId(), "Emergency fast-track within approved cap; notify landlord.", 0L);
        }
        return ResponseEntity.status(HttpStatus.CREATED).body(q);
    }

    @Operation(summary = "Approve or reject repair quote — blocks self-approval and enforces ceiling")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PatchMapping("/quotes/{quoteId}/decision")
    public ResponseEntity<?> decideQuote(@PathVariable UUID quoteId, @Valid @RequestBody QuoteDecisionRequest req, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var q = quotes.findById(quoteId).orElse(null);
        if (q == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Quote not found."));
        if (!"PENDING".equals(q.getStatus()))
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Quote is already " + q.getStatus()));
        if (q.getValidUntil().isBefore(Instant.now())) {
            q.setStatus("EXPIRED");
            quotes.save(q);
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Quote expired."));
        }

        var t = tickets.findById(q.getTicketId()).orElseThrow();
        var unit = units.findById(t.getUnitId()).orElseThrow();
        if (!authority.hasPropertyAccess(actorId, authority.role(jwt), unit.getProperty())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Ticket is outside your property scope."));
        }
        if (!authority.canApproveAmount(actorId, authority.role(jwt), unit.getProperty(), q.getTotalMinor(), q.getSubmittedBy())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Self-approval forbidden or amount exceeds authority limit; escalate to landlord."));
        }
        String decision = req.decision().trim().toUpperCase(Locale.ROOT);
        if ("APPROVED".equals(decision) && "TENANT".equals(q.getPayer()) && !q.isTenantConsented()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Explicit tenant consent required for tenant-funded repair."));
        }

        q.setStatus(decision);
        q.setDecidedBy(actorId);
        q.setDecisionReason(req.reason());
        quotes.save(q);
        audit.record("REPAIR_QUOTE", q.getId(), "PENDING", decision, actorId, authority.role(jwt), t.getPropertyId(), req.reason(), 0L);
        return ResponseEntity.ok(q);
    }

    @Operation(summary = "Complete work order and move ticket to RESOLVED for verification (C05)")
    @PreAuthorize("hasAnyRole('CARETAKER', 'AGENT', 'ADMIN')")
    @Transactional
    @PatchMapping("/work-orders/{woId}/complete")
    public ResponseEntity<?> completeWorkOrder(@PathVariable UUID woId, @Valid @RequestBody CompleteWorkOrderRequest req, @AuthenticationPrincipal Jwt jwt) {
        var wo = workOrders.findById(woId).orElse(null);
        if (wo == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "WorkOrder not found."));
        var t = tickets.findById(wo.getTicketId()).orElseThrow();
        if (!hasPropertyScope(t, jwt)) return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Ticket is outside your property scope."));
        wo.setActualCostMinor(req.actualCostMinor());
        wo.setEvidenceUrls(req.evidenceUrls());
        wo.setStatus("COMPLETED");
        workOrders.save(wo);

        t.setStatus("RESOLVED");
        t.setDueAt(Instant.now().plus(DeadlinePolicy.REPAIR_VERIFY_ESCALATION));
        tickets.save(t);
        audit.record("MAINTENANCE", t.getId(), "IN_PROGRESS", "RESOLVED", authority.userId(jwt), authority.role(jwt), t.getPropertyId(), "WorkOrder completed", t.getVersion());
        return ResponseEntity.ok(t);
    }

    @Operation(summary = "Caretaker confirms physical completion before administrative closure")
    @PreAuthorize("hasRole('CARETAKER')")
    @Transactional
    @PostMapping("/work-orders/{woId}/physical-verify")
    public ResponseEntity<?> verifyPhysicalCompletion(@PathVariable UUID woId, @AuthenticationPrincipal Jwt jwt) {
        var wo = workOrders.findById(woId).orElse(null);
        if (wo == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "WorkOrder not found."));
        if (!"COMPLETED".equals(wo.getStatus()))
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Only completed work orders can be physically verified."));
        var ticket = tickets.findById(wo.getTicketId()).orElseThrow();
        var unit = units.findById(ticket.getUnitId()).orElseThrow();
        var actorId = authority.userId(jwt);
        if (unit.getProperty().getCaretaker() == null
                || !unit.getProperty().getCaretaker().getId().equals(actorId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Only the caretaker linked to this property may verify completion."));
        }
        ticket.setPhysicalVerifiedBy(actorId);
        tickets.save(ticket);
        audit.record("MAINTENANCE", ticket.getId(), "RESOLVED", "RESOLVED", actorId,
                authority.role(jwt), ticket.getPropertyId(), "Caretaker physically verified work order " + woId, ticket.getVersion());
        return ResponseEntity.ok(Map.of("ticketId", ticket.getId(), "physicalVerified", true));
    }

    @Operation(summary = "Tenant feedback (separate from closure)")
    @PreAuthorize("hasRole('TENANT')")
    @Transactional
    @PostMapping("/{id}/feedback")
    public ResponseEntity<?> feedback(@PathVariable UUID id, @RequestBody Map<String, String> body, @AuthenticationPrincipal Jwt jwt) {
        var t = tickets.findById(id).orElse(null);
        if (t == null || !t.getTenantId().equals(authority.userId(jwt))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
        }
        t.setTenantFeedback(body.getOrDefault("feedback", ""));
        tickets.save(t);
        return ResponseEntity.ok(Map.of("status", t.getStatus(), "feedbackRecorded", true));
    }

    @Operation(summary = "Independently verify resolution — CLOSED is immutable; failed check reopens IN_PROGRESS (AD09 / QA10)")
    @PreAuthorize("hasRole('ADMIN')")
    @Transactional
    @PatchMapping("/{id}/verify")
    public ResponseEntity<?> verify(@PathVariable UUID id, @Valid @RequestBody VerifyRequest req, @AuthenticationPrincipal Jwt jwt) {
        UUID actorId = authority.userId(jwt);
        var t = tickets.findById(id).orElse(null);
        if (t == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Ticket not found."));
        if ("CLOSED".equals(t.getStatus()))
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "CLOSED tickets are immutable."));
        if (!"RESOLVED".equals(t.getStatus()))
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Only RESOLVED tickets can be verified."));
        if (!hasPropertyScope(t, jwt)) return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Ticket is outside your property scope."));
        var unit = units.findById(t.getUnitId()).orElseThrow();
        if (unit.getProperty().getCaretaker() != null && t.getPhysicalVerifiedBy() == null) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "A linked caretaker must verify physical completion before administrative closure."));
        }

        if (!req.passed()) {
            t.setStatus("IN_PROGRESS");
            tickets.save(t);
            var rework = workOrders.save(WorkOrder.builder().ticketId(t.getId()).technicianId(t.getAssignedTo()).status("REWORK_REQUIRED").createdAt(Instant.now()).build());
            audit.record("MAINTENANCE", t.getId(), "RESOLVED", "IN_PROGRESS", actorId, authority.role(jwt), t.getPropertyId(), "Verification failed: " + req.notes(), t.getVersion());
            return ResponseEntity.ok(Map.of("ticket", t, "reworkOrderId", rework.getId()));
        }

        t.setStatus("CLOSED");
        t.setClosureReason(req.closureReason() == null ? "RESOLVED" : req.closureReason().toUpperCase(Locale.ROOT));
        t.setClosedBy(actorId);
        tickets.save(t);
        audit.record("MAINTENANCE", t.getId(), "RESOLVED", "CLOSED", actorId, authority.role(jwt), t.getPropertyId(), t.getClosureReason(), t.getVersion());
        return ResponseEntity.ok(t);
    }

    @Operation(summary = "Report recurrence against a CLOSED ticket (creates a new linked ticket, QA10)")
    @PreAuthorize("hasRole('TENANT')")
    @Transactional
    @PostMapping("/{id}/recurrence")
    public ResponseEntity<?> recurrence(@PathVariable UUID id, @RequestBody Map<String, String> body, @AuthenticationPrincipal Jwt jwt) {
        UUID tenantId = authority.userId(jwt);
        var oldTicket = tickets.findById(id).orElse(null);
        if (oldTicket == null || !oldTicket.getTenantId().equals(tenantId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
        }
        var linked = tickets.save(MaintenanceTicket.builder()
                .unitId(oldTicket.getUnitId()).propertyId(oldTicket.getPropertyId()).tenantId(tenantId)
                .assignedTo(oldTicket.getAssignedTo()).parentTicketId(oldTicket.getId())
                .category(oldTicket.getCategory()).priority("HIGH")
                .description(body.getOrDefault("description", "Issue recurred")).status("OPEN")
                .dueAt(Instant.now().plus(DeadlinePolicy.REPAIR_ACK_ESCALATION)).createdAt(Instant.now()).build());
        return ResponseEntity.status(HttpStatus.CREATED).body(linked);
    }

    public record CreateTicketRequest(@NotNull UUID unitId, @NotBlank String category, @NotBlank String priority,
                                      @NotBlank String description, String photoUrls, String accessWindow,
                                      CostBearer costBearer, MaintenanceUrgency urgency) {
    }

    public record SubmitQuoteRequest(@NotBlank String supplier, @Positive long totalMinor, @NotBlank String payer,
                                     @NotNull @Future Instant validUntil, boolean tenantConsented) {
    }

    public record QuoteDecisionRequest(@NotBlank String decision, String reason) {
    }

    public record CompleteWorkOrderRequest(@PositiveOrZero long actualCostMinor, @NotBlank String evidenceUrls) {
    }

    public record VerifyRequest(boolean passed, String closureReason, String notes) {
    }

    private boolean hasPropertyScope(MaintenanceTicket ticket, Jwt jwt) {
        var unit = units.findById(ticket.getUnitId()).orElse(null);
        return unit != null && authority.hasPropertyAccess(
                authority.userId(jwt), authority.role(jwt), unit.getProperty());
    }
}