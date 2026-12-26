package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.MaintenanceStatus;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UpdateMaintenanceStatusRequest;
import com.projectx.projectx1.dto.entity.MaintenanceRequest;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.repo.MaintenanceRequestRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.dto.request.CreateMaintenanceRequest;
import com.projectx.projectx1.dto.response.MaintenanceRequestResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Handles tenant maintenance request submission, listing, and status updates for occupied units.
 */
@RestController
@RequestMapping("/api/maintenance-requests")
@RequiredArgsConstructor
@Tag(name = "Maintenance Requests", description = "Submit and track unit maintenance issues")
public class MaintenanceRequestController {

    private final MaintenanceRequestRepository maintenanceRepository;

    private final UnitRepository unitRepository;

    private final UserRepository userRepository;

    @Operation(summary = "Submit a maintenance request", description = "Allows an authenticated TENANT with an OCCUPIED unit to report a maintenance issue.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Maintenance request created", content = @Content(schema = @Schema(implementation = MaintenanceRequestResponse.class))),
            @ApiResponse(responseCode = "400", description = "Unit is not occupied or has no assigned handler"),
            @ApiResponse(responseCode = "403", description = "Unit does not belong to this tenant"),
            @ApiResponse(responseCode = "404", description = "Unit not found")
    })
    @PreAuthorize("hasRole('TENANT')")
    @PostMapping
    public ResponseEntity<?> createRequest(
            @Valid @RequestBody CreateMaintenanceRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        var tenantId = UUID.fromString(jwt.getSubject());
        var unit = unitRepository.findById(request.unitId()).orElse(null);

        if (unit == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Unit not found."));
        }
        if (unit.getStatus() != UnitStatus.OCCUPIED) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Maintenance requests can only be created for OCCUPIED units."));
        }
        if (unit.getReservedByTenant() == null || !unit.getReservedByTenant().getId().equals(tenantId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "You can only submit maintenance requests for your own unit."));
        }

        var tenant = (Tenant) userRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Tenant account not found."));

        var property = unit.getProperty();
        // Auto-assign to Caretaker if present, otherwise Agent, otherwise Landlord
        var assignee = property.getCaretaker() != null
                ? property.getCaretaker()
                : (property.getAgent() != null ? property.getAgent() : property.getLandlord());

        if (assignee == null) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "This property has no assigned Caretaker, Agent, or Landlord to handle maintenance."));
        }

        var entity = MaintenanceRequest.builder()
                .unit(unit)
                .tenant(tenant)
                .assignedTo(assignee)
                .category(request.category())
                .priority(request.priority())
                .status(MaintenanceStatus.OPEN)
                .description(request.description())
                .photoUrls(request.photoUrls())
                .build();

        var saved = maintenanceRepository.save(entity);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(MaintenanceRequestResponse.from(saved));
    }

    @Operation(
            summary = "List visible maintenance requests",
            description = "Returns maintenance requests scoped to the authenticated user (Tenant, Caretaker, Agent, or Landlord)."
    )
    @GetMapping
    public ResponseEntity<List<MaintenanceRequestResponse>> listMyRequests(
            @AuthenticationPrincipal Jwt jwt,
            Authentication auth) {

        var userId = UUID.fromString(jwt.getSubject());

        var results = isAdmin(auth)
                ? maintenanceRepository.findAll(Sort.by(Sort.Direction.DESC, "createdAt"))
                : maintenanceRepository.findAllVisibleToUser(userId);

        return ResponseEntity.ok(results.stream().map(MaintenanceRequestResponse::from).toList());
    }

    @Operation(
            summary = "Update maintenance request status",
            description = "Allows the assigned Caretaker, Agent, Landlord, or ADMIN to move status through OPEN → IN_PROGRESS → RESOLVED → CLOSED."
    )
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Maintenance request updated", content = @Content(schema = @Schema(implementation = MaintenanceRequestResponse.class))),
            @ApiResponse(responseCode = "400", description = "Cannot update a CLOSED maintenance request"),
            @ApiResponse(responseCode = "403", description = "Forbidden"),
            @ApiResponse(responseCode = "404", description = "Maintenance request not found")
    })
    @PreAuthorize("hasAnyRole('CARETAKER', 'AGENT', 'LANDLORD', 'ADMIN')")
    @PatchMapping("/{id}")
    public ResponseEntity<?> updateStatus(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateMaintenanceStatusRequest request,
            @AuthenticationPrincipal Jwt jwt,
            Authentication auth) {

        var userId = UUID.fromString(jwt.getSubject());
        var entity = maintenanceRepository.findById(id).orElse(null);

        if (entity == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Maintenance request not found."));
        }

        if (entity.getStatus() == MaintenanceStatus.CLOSED) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Cannot update a CLOSED maintenance request."));
        }

        var property = entity.getUnit().getProperty();
        var isAuthorized = isAdmin(auth)
                || (property.getCaretaker() != null && property.getCaretaker().getId().equals(userId))
                || (property.getAgent() != null && property.getAgent().getId().equals(userId))
                || (property.getLandlord() != null && property.getLandlord().getId().equals(userId));

        if (!isAuthorized) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "You are not authorized to update this maintenance request."));
        }

        entity.setStatus(request.status());
        if (request.resolutionNotes() != null && !request.resolutionNotes().isBlank()) {
            entity.setResolutionNotes(request.resolutionNotes());
        }

        var updated = maintenanceRepository.save(entity);
        return ResponseEntity.ok(MaintenanceRequestResponse.from(updated));
    }

    private boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}