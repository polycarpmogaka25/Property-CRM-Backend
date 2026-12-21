package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.VacationNoticeStatus;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.entity.VacationNotice;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.dto.repo.VacationNoticeRepository;
import com.projectx.projectx1.dto.request.CreateVacationNoticeRequest;
import com.projectx.projectx1.dto.request.UpdateVacationNoticeRequest;
import com.projectx.projectx1.dto.request.VacationNoticeResponse;
import io.swagger.v3.oas.annotations.Operation;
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
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/vacation-notices")
@RequiredArgsConstructor
@Tag(name = "Vacation Notices", description = "Submit and process tenant move-out notices and deposit refunds")
public class VacationNoticeController {

    private static final long STANDARD_NOTICE_DAYS = 30L;

    private final VacationNoticeRepository noticeRepository;
    private final UnitRepository unitRepository;
    private final UserRepository userRepository;

    @Operation(
            summary = "Submit a vacation notice",
            description = "Allows an authenticated TENANT to submit a move-out notice. Automatically flags short notice (< 30 days)."
    )
    @PreAuthorize("hasRole('TENANT')")
    @PostMapping
    public ResponseEntity<?> submitNotice(
            @Valid @RequestBody CreateVacationNoticeRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        if (request.intendedMoveOutDate().isBefore(LocalDate.now())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Intended move-out date cannot be in the past."));
        }

        var tenantId = UUID.fromString(jwt.getSubject());
        var unit = unitRepository.findById(request.unitId()).orElse(null);

        if (unit == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Unit not found."));
        }
        if (unit.getStatus() != UnitStatus.OCCUPIED) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Vacation notices can only be submitted for OCCUPIED units."));
        }
        if (unit.getReservedByTenant() == null || !unit.getReservedByTenant().getId().equals(tenantId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "You can only submit a vacation notice for your own unit."));
        }

        boolean hasActiveNotice = noticeRepository.existsByUnitIdAndStatusIn(
                unit.getId(),
                List.of(VacationNoticeStatus.SUBMITTED,
                        VacationNoticeStatus.ACKNOWLEDGED,
                        VacationNoticeStatus.INSPECTION_PENDING)
        );
        if (hasActiveNotice) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "An active vacation notice already exists for this unit."));
        }

        var tenant = (Tenant) userRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Tenant account not found."));

        boolean isShortNotice = ChronoUnit.DAYS.between(LocalDate.now(), request.intendedMoveOutDate())
                < STANDARD_NOTICE_DAYS;

        var notice = VacationNotice.builder()
                .unit(unit)
                .tenant(tenant)
                .intendedMoveOutDate(request.intendedMoveOutDate())
                .shortNotice(isShortNotice)
                .reason(request.reason())
                .status(VacationNoticeStatus.SUBMITTED)
                .build();

        var saved = noticeRepository.save(notice);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(VacationNoticeResponse.from(saved));
    }

    @Operation(
            summary = "List visible vacation notices",
            description = "Returns vacation notices scoped to the authenticated user (Tenant, Caretaker, Agent, or Landlord)."
    )
    @GetMapping
    public ResponseEntity<List<VacationNoticeResponse>> listNotices(
            @AuthenticationPrincipal Jwt jwt,
            Authentication auth) {

        var userId = UUID.fromString(jwt.getSubject());

        List<VacationNotice> results = isAdmin(auth)
                ? noticeRepository.findAll(Sort.by(Sort.Direction.ASC, "intendedMoveOutDate"))
                : noticeRepository.findAllVisibleToUser(userId);

        return ResponseEntity.ok(results.stream().map(VacationNoticeResponse::from).toList());
    }

    @Operation(
            summary = "Update vacation notice status",
            description = "Tenants may only WITHDRAW. Caretakers/Landlords can acknowledge, inspect, and mark COMPLETED (which releases the unit)."
    )
    @Transactional
    @PatchMapping("/{id}")
    public ResponseEntity<?> updateNotice(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateVacationNoticeRequest request,
            @AuthenticationPrincipal Jwt jwt,
            Authentication auth) {

        var userId = UUID.fromString(jwt.getSubject());
        var notice = noticeRepository.findById(id).orElse(null);

        if (notice == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Vacation notice not found."));
        }

        if (notice.getStatus() == VacationNoticeStatus.COMPLETED
                || notice.getStatus() == VacationNoticeStatus.WITHDRAWN) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Cannot update a " + notice.getStatus() + " vacation notice."));
        }

        var unit = notice.getUnit();
        var property = unit.getProperty();

        boolean admin = isAdmin(auth);
        boolean isTenantOwner = notice.getTenant().getId().equals(userId);
        boolean isStaffOrLandlord = (property.getCaretaker() != null && property.getCaretaker().getId().equals(userId))
                || (property.getLandlord() != null && property.getLandlord().getId().equals(userId));

        if (!admin && !isTenantOwner && !isStaffOrLandlord) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "You are not authorized to update this vacation notice."));
        }

        if (isTenantOwner && !isStaffOrLandlord && !admin
                && request.status() != VacationNoticeStatus.WITHDRAWN) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Tenants can only withdraw a vacation notice."));
        }

        notice.setStatus(request.status());
        if (request.inspectionNotes() != null && !request.inspectionNotes().isBlank()) {
            notice.setInspectionNotes(request.inspectionNotes());
        }
        if (request.depositRefundStatus() != null) {
            notice.setDepositRefundStatus(request.depositRefundStatus());
        }
        if (request.depositRefundAmount() != null) {
            notice.setDepositRefundAmount(request.depositRefundAmount());
        }

        // Release unit once move-out inspection is COMPLETED
        if (request.status() == VacationNoticeStatus.COMPLETED) {
            UnitStatus nextStatus = request.postMoveOutUnitStatus() != null
                    ? request.postMoveOutUnitStatus()
                    : UnitStatus.AVAILABLE;
            unit.setStatus(nextStatus);
            unit.setReservedByTenant(null);
            unit.setReservedUntil(null);
            unitRepository.save(unit);
        }

        var updated = noticeRepository.save(notice);
        return ResponseEntity.ok(VacationNoticeResponse.from(updated));
    }

    private boolean isAdmin(Authentication auth) {
        return auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}