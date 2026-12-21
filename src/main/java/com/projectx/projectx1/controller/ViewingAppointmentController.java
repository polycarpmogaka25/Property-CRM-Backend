package com.projectx.projectx1.controller;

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
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/viewings")
@RequiredArgsConstructor
@Tag(name = "Viewing Appointments", description = "Book, view, confirm, reschedule, and cancel property viewings")
public class ViewingAppointmentController {

    private final ViewingAppointmentRepository viewingRepository;
    private final PropertyRepository propertyRepository;
    private final UnitRepository unitRepository;
    private final UserRepository userRepository;

    @Operation(
            summary = "Book a viewing appointment",
            description = "Allows an authenticated TENANT to request a viewing date with the property's assigned Agent or Caretaker."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Viewing requested",
                    content = @Content(schema = @Schema(implementation = ViewingAppointmentResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid input, unit mismatch, or no assigned host"),
            @ApiResponse(responseCode = "404", description = "Property or unit not found")
    })
    @PreAuthorize("hasRole('TENANT')")
    @PostMapping
    public ResponseEntity<?> bookViewing(
            @Valid @RequestBody CreateViewingRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        var tenantId = UUID.fromString(jwt.getSubject());
        var tenant = (Tenant) userRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Tenant account not found."));

        var property = propertyRepository.findById(request.propertyId()).orElse(null);
        if (property == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Property not found."));
        }

        // Resolve host: prefer assigned Agent, fallback to Caretaker
        var host = property.getAgent() != null ? property.getAgent() : property.getCaretaker();
        if (host == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "This property has no assigned Agent or Caretaker to host viewings."));
        }

        Unit unit = null;
        if (request.unitId() != null) {
            unit = unitRepository.findById(request.unitId()).orElse(null);
            if (unit == null) {
                return ResponseEntity.status(HttpStatus.NOT_FOUND)
                        .body(Map.of("error", "Unit not found."));
            }
            if (!unit.getProperty().getId().equals(property.getId())) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Selected unit does not belong to the specified property."));
            }
            if (unit.getStatus() != UnitStatus.AVAILABLE) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Unit is currently " + unit.getStatus() + " and unavailable for viewing."));
            }
        }

        ViewingAppointment appointment = ViewingAppointment.builder()
                .property(property)
                .unit(unit)
                .tenant(tenant)
                .host(host)
                .scheduledAt(request.scheduledAt())
                .status(ViewingStatus.PENDING)
                .notes(request.notes())
                .build();

        var saved = viewingRepository.save(appointment);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ViewingAppointmentResponse.from(saved));
    }

    @Operation(
            summary = "List visible viewing appointments",
            description = "Returns viewings scoped to the authenticated user (Tenant, assigned Agent/Caretaker, or Landlord)."
    )
    @GetMapping
    public ResponseEntity<?> listMyViewings(
            @AuthenticationPrincipal Jwt jwt,
            Authentication auth) {

        var userId = UUID.fromString(jwt.getSubject());

        List<ViewingAppointment> results = isAdmin(auth)
                ? viewingRepository.findAll()
                : viewingRepository.findAllVisibleToUser(userId);

        return ResponseEntity.ok(
                results.stream().map(ViewingAppointmentResponse::from).toList()
        );
    }

    @Operation(
            summary = "Update viewing status",
            description = "Allows the assigned Agent, Caretaker, or Landlord to confirm, reschedule, complete, or cancel. Tenants may only cancel."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Viewing updated",
                    content = @Content(schema = @Schema(implementation = ViewingAppointmentResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid state transition or missing reschedule date"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Viewing appointment not found")
    })
    @PatchMapping("/{id}/status")
    public ResponseEntity<?> updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateViewingStatusRequest request,
            @AuthenticationPrincipal Jwt jwt,
            Authentication auth) {

        UUID userId = UUID.fromString(jwt.getSubject());
        ViewingAppointment appointment = viewingRepository.findById(id).orElse(null);

        if (appointment == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Viewing appointment not found."));
        }

        if (appointment.getStatus() == ViewingStatus.COMPLETED
                || appointment.getStatus() == ViewingStatus.CANCELLED) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Cannot update a " + appointment.getStatus() + " viewing appointment."));
        }

        boolean admin = isAdmin(auth);
        boolean isTenantOwner = appointment.getTenant().getId().equals(userId);
        boolean isHostOrLandlord =
                (appointment.getHost() != null && appointment.getHost().getId().equals(userId))
                        || (appointment.getProperty().getLandlord() != null
                        && appointment.getProperty().getLandlord().getId().equals(userId));

        if (!admin && !isTenantOwner && !isHostOrLandlord) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "You are not authorized to update this viewing."));
        }

        // Tenants are only allowed to cancel their own viewing
        if (isTenantOwner && !isHostOrLandlord && !admin && request.status() != ViewingStatus.CANCELLED) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Tenants can only cancel a viewing appointment."));
        }

        if (request.status() == ViewingStatus.RESCHEDULED) {
            if (request.rescheduledAt() == null) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "rescheduledAt is required when status is RESCHEDULED."));
            }
            if (request.rescheduledAt().isBefore(Instant.now())) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "rescheduledAt must be in the future."));
            }
            appointment.setScheduledAt(request.rescheduledAt());
        }

        appointment.setStatus(request.status());
        if (request.notes() != null && !request.notes().isBlank()) {
            appointment.setNotes(request.notes());
        }

        var updated = viewingRepository.save(appointment);
        return ResponseEntity.ok(ViewingAppointmentResponse.from(updated));
    }

    private boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}