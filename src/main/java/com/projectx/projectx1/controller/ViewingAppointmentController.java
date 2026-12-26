package com.projectx.projectx1.controller;

import com.projectx.projectx1.config.DeadlinePolicy;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.ViewingStatus;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.entity.ViewingAppointment;
import com.projectx.projectx1.dto.repo.PropertyRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.dto.repo.ViewingAppointmentRepository;
import com.projectx.projectx1.dto.request.CreateViewingRequest;
import com.projectx.projectx1.dto.request.UpdateViewingStatusRequest;
import com.projectx.projectx1.dto.response.ViewingAppointmentResponse;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.Instant;
import java.util.*;

/**
 * Coordinates property viewing bookings, host conflict checks, confirmations, and status transitions.
 */
@RestController
@RequestMapping("/api/viewings")
@RequiredArgsConstructor
@Tag(name = "Viewing Appointments", description = "T03, AG03, C01 viewing coordination")
public class ViewingAppointmentController {

    private static final Set<ViewingStatus> ACTIVE = EnumSet.of(
            ViewingStatus.PENDING, ViewingStatus.CONFIRMED, ViewingStatus.RESCHEDULED);

    private static final Duration SLOT_DURATION = Duration.ofMinutes(30);

    private final ViewingAppointmentRepository viewingRepository;

    private final PropertyRepository propertyRepository;

    private final UnitRepository unitRepository;

    private final UserRepository userRepository;

    private final AuthorityService authority;

    private final AuditService auditService;

    @Operation(summary = "Book a viewing appointment (Agent preferred, Caretaker fallback)")
    @PreAuthorize("hasRole('TENANT')")
    @Transactional
    @PostMapping
    public ResponseEntity<?> bookViewing(@Valid @RequestBody CreateViewingRequest request, @AuthenticationPrincipal Jwt jwt) {

        var tenantId = authority.userId(jwt);

        var user = userRepository.findById(tenantId).orElse(null);

        if (!(user instanceof Tenant tenant)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Valid tenant account required."));
        }
        if (request.scheduledAt() == null || !request.scheduledAt().isAfter(Instant.now())) {
            return ResponseEntity.badRequest().body(Map.of("error", "scheduledAt must be in the future."));
        }

        var property = propertyRepository.findById(request.propertyId()).orElse(null);

        if (property == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Property not found."));
        }

        var host = property.getAgent() != null ? property.getAgent() : property.getCaretaker();

        if (host == null) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "This property has no assigned Agent or Caretaker to host viewings."));
        }

        Unit unit = null;
        if (request.unitId() != null) {
            unit = unitRepository.findById(request.unitId()).orElse(null);
            if (unit == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Unit not found."));
            }
            if (!unit.getProperty().getId().equals(property.getId())) {
                return ResponseEntity.badRequest().body(Map.of("error", "Selected unit does not belong to the specified property."));
            }
            if (unit.getStatus() != UnitStatus.AVAILABLE || unit.isArchived()) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Map.of("error", "Unit is currently " + unit.getStatus() + " and unavailable for viewing."));
            }
        }

        // Prevent overlapping host bookings in a 30-minute window
        var startWindow = request.scheduledAt().minus(SLOT_DURATION);
        var endWindow = request.scheduledAt().plus(SLOT_DURATION);
        if (viewingRepository.existsByHostIdAndStatusInAndScheduledAtBetween(
                host.getId(), ACTIVE, startWindow, endWindow)) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Assigned host already has an overlapping appointment."));
        }

        var now = Instant.now();
        var appointment = ViewingAppointment.builder()
                .property(property)
                .unit(unit)
                .tenant(tenant)
                .host(host)
                .scheduledAt(request.scheduledAt())
                .confirmationDeadline(DeadlinePolicy.viewingConfirmationDeadline(now, request.scheduledAt()))
                .timeZone(DeadlinePolicy.NAIROBI.getId())
                .meetingPoint(property.getName() + " Main Gate")
                .status(ViewingStatus.PENDING)
                .notes(clean(request.notes()))
                .build();

        var saved = viewingRepository.save(appointment);
        auditService.record("VIEWING", saved.getId(), "NEW", saved.getStatus().name(),
                tenantId, authority.role(jwt), property.getId(), "Booked viewing", saved.getVersion());

        return ResponseEntity.status(HttpStatus.CREATED).body(ViewingAppointmentResponse.from(saved));
    }

    @Operation(summary = "List visible viewing appointments")
    @Transactional(readOnly = true)
    @GetMapping
    public ResponseEntity<List<ViewingAppointmentResponse>> listMyViewings(@AuthenticationPrincipal Jwt jwt, Authentication auth) {
        var userId = authority.userId(jwt);
        var results = authority.isAdmin(auth)
                ? viewingRepository.findAll()
                : viewingRepository.findAllVisibleToUser(userId);
        return ResponseEntity.ok(results.stream().map(ViewingAppointmentResponse::from).toList());
    }

    @Operation(summary = "Update viewing status, propose reschedule, or record no-show")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD', 'AGENT', 'CARETAKER', 'TENANT')")
    @Transactional
    @PatchMapping("/{id}/status")
    public ResponseEntity<?> updateStatus(@PathVariable UUID id, @Valid @RequestBody UpdateViewingStatusRequest request, @AuthenticationPrincipal Jwt jwt, Authentication auth) {

        var userId = authority.userId(jwt);
        var appointment = viewingRepository.findById(id).orElse(null);
        if (appointment == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Viewing appointment not found."));
        }

        // Check authorization FIRST to prevent state probing
        var admin = authority.isAdmin(auth);

        var isTenantOwner = appointment.getTenant().getId().equals(userId);
        var actorRole = authority.role(jwt);
        var canApprove = authority.canApproveViewing(userId, actorRole, appointment.getProperty());
        var isHostOrLandlord = (appointment.getHost() != null && appointment.getHost().getId().equals(userId))
                || (appointment.getProperty().getLandlord() != null
                && appointment.getProperty().getLandlord().getId().equals(userId))
                || canApprove;

        if (!admin && !isTenantOwner && !isHostOrLandlord) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "You are not authorized to access this viewing."));
        }

        // Terminal-state guard
        if (appointment.getStatus().isTerminal()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Cannot modify a terminal viewing (" + appointment.getStatus() + ").",
                            "currentState", appointment.getStatus().name()));
        }

        var target = request.status();

        if (target == ViewingStatus.PENDING) {
            return ResponseEntity.badRequest().body(Map.of("error", "Cannot revert a viewing back to PENDING."));
        }
        var tenantAcceptingReschedule = isTenantOwner
                && appointment.getStatus() == ViewingStatus.RESCHEDULED
                && appointment.getProposedAt() != null
                && target == ViewingStatus.CONFIRMED;
        if (target == ViewingStatus.CONFIRMED && !tenantAcceptingReschedule && !canApprove) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "You are not authorized to approve viewings for this property."));
        }

        // Tenant permissions: CANCEL active OR accept a host-proposed reschedule
        if (isTenantOwner && !isHostOrLandlord && !admin) {
            var acceptingProposal = appointment.getStatus() == ViewingStatus.RESCHEDULED
                    && appointment.getProposedAt() != null
                    && target == ViewingStatus.CONFIRMED;
            if (target != ViewingStatus.CANCELLED && !acceptingProposal) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Tenants may only CANCEL an active viewing or accept a proposed reschedule."));
            }
            if (acceptingProposal) {
                appointment.setScheduledAt(appointment.getProposedAt());
                appointment.setProposedAt(null);
            }
        }

        // Host / Management validations
        if (target == ViewingStatus.RESCHEDULED) {
            if (request.rescheduledAt() == null || !request.rescheduledAt().isAfter(Instant.now())) {
                return ResponseEntity.badRequest().body(Map.of("error", "Future rescheduledAt is required."));
            }
            // Keep scheduledAt until tenant accepts proposedAt
            appointment.setProposedAt(request.rescheduledAt());
            appointment.setConfirmationDeadline(DeadlinePolicy.viewingConfirmationDeadline(Instant.now(), request.rescheduledAt()));
        }

        if (target == ViewingStatus.CONFIRMED && appointment.getUnit() != null
                && appointment.getUnit().getStatus() != UnitStatus.AVAILABLE) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Unit is no longer AVAILABLE."));
        }

        if (target == ViewingStatus.HOST_NO_SHOW || target == ViewingStatus.TENANT_NO_SHOW) {
            Instant graceEnd = appointment.getScheduledAt().plus(DeadlinePolicy.NO_SHOW_GRACE);
            if (appointment.getStatus() != ViewingStatus.CONFIRMED || Instant.now().isBefore(graceEnd)) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Map.of("error", "No-show can only be recorded for a CONFIRMED visit after the 15-minute grace period."));
            }
        }

        var prior = appointment.getStatus().name();
        appointment.setStatus(target);
        if (target == ViewingStatus.CONFIRMED && !tenantAcceptingReschedule) {
            appointment.setApprovedBy(userRepository.findById(userId).orElseThrow());
            appointment.setApprovedAt(Instant.now());
        }
        appointment.setStatusReason(clean(request.notes()));
        appendNote(appointment, request.notes());

        var updated = viewingRepository.save(appointment);
        auditService.record("VIEWING", updated.getId(), prior, target.name(),
                userId, authority.role(jwt), updated.getProperty().getId(), clean(request.notes()), updated.getVersion());

        return ResponseEntity.ok(ViewingAppointmentResponse.from(updated));
    }

    private void appendNote(ViewingAppointment v, String note) {
        String c = clean(note);
        if (c == null)
            return;
        var merged = (v.getNotes() == null || v.getNotes().isBlank()) ? c : v.getNotes() + "\n" + c;
        v.setNotes(merged.length() > 1000 ? merged.substring(0, 1000) : merged);
    }

    private String clean(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }
}