package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.AuthProvider;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Admin;
import com.projectx.projectx1.dto.entity.Agent;
import com.projectx.projectx1.dto.entity.Caretaker;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.User;
import com.projectx.projectx1.dto.entity.entity.StaffAssignment;
import com.projectx.projectx1.dto.entity.entity.StaffInvitation;
import com.projectx.projectx1.dto.repo.PropertyRepository;
import com.projectx.projectx1.dto.repo.StaffAssignmentRepository;
import com.projectx.projectx1.dto.repo.StaffInvitationRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;

@RestController
@RequestMapping("/api/invitations")
@RequiredArgsConstructor
@Tag(name = "Staff Access", description = "AD01 staff provisioning and revocation")
public class StaffInvitationController {

    private final StaffInvitationRepository invitationRepo;
    private final StaffAssignmentRepository assignmentRepo;
    private final PropertyRepository propertyRepo;
    private final UserRepository userRepo;
    private final PasswordEncoder passwordEncoder;
    private final AuthorityService authority;
    private final AuditService auditService;

    public record InviteRequest(
            @Email @NotBlank String email,
            @NotNull UserRole role,
            @NotNull UUID propertyId,
            @PositiveOrZero long approvalLimitMinor,
            boolean financialAuthority,
            boolean canCompleteDeparture,
            @NotNull @Future Instant expiresAt
    ) {}

    public record AcceptInviteRequest(
            @NotBlank String token,
            @NotBlank String fullName,
            @Pattern(regexp = "^\\+[1-9]\\d{6,14}$") String phoneNumber,
            @NotBlank @Size(min = 10) String password
    ) {}

    @Operation(summary = "Invite staff member scoped to a property")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping
    public ResponseEntity<?> invite(@Valid @RequestBody InviteRequest req, @AuthenticationPrincipal Jwt jwt) {
        UUID actorId = authority.userId(jwt);
        UserRole actorRole = authority.role(jwt);

        if (req.role() == UserRole.TENANT) {
            return ResponseEntity.badRequest().body(Map.of("error", "Use public registration for TENANT accounts."));
        }
        if (actorRole != UserRole.ADMIN && req.role() == UserRole.ADMIN) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Cannot elevate to ADMIN."));
        }

        var property = propertyRepo.findById(req.propertyId()).orElse(null);
        if (property == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Property not found."));
        if (!authority.hasPropertyAccess(actorId, actorRole, property)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Out-of-scope property assignment."));
        }

        byte[] rawBytes = new byte[24];
        new SecureRandom().nextBytes(rawBytes);
        String rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(rawBytes);

        var saved = invitationRepo.save(StaffInvitation.builder()
                .email(req.email().trim().toLowerCase(Locale.ROOT))
                .role(req.role())
                .propertyId(req.propertyId())
                .approvalLimitMinor(req.approvalLimitMinor())
                .financialAuthority(req.financialAuthority())
                .canCompleteDeparture(req.canCompleteDeparture())
                .tokenHash(sha256(rawToken))
                .expiresAt(req.expiresAt())
                .invitedBy(actorId)
                .status("PENDING")
                .build());

        auditService.record("STAFF_INVITE", saved.getId(), "NEW", "PENDING", actorId, actorRole, req.propertyId(), "Invited " + req.role(), 0L);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("id", saved.getId(), "token", rawToken, "expiresAt", saved.getExpiresAt()));
    }

    @SecurityRequirements
    @Operation(summary = "Accept a staff invitation (public endpoint using one-time token)")
    @Transactional
    @PostMapping("/accept")
    public ResponseEntity<?> accept(@Valid @RequestBody AcceptInviteRequest req) {
        var invite = invitationRepo.findByTokenHash(sha256(req.token())).orElse(null);
        if (invite == null || !"PENDING".equals(invite.getStatus())) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Invitation is invalid or already used."));
        }
        if (invite.getExpiresAt().isBefore(Instant.now())) {
            invite.setStatus("EXPIRED");
            invitationRepo.save(invite);
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Invitation has expired. Request a new one."));
        }

        var property = propertyRepo.findById(invite.getPropertyId()).orElse(null);
        if (property == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Property not found."));
        }

        var existingUser = userRepo.findByEmailIgnoreCase(invite.getEmail());
        if (existingUser.isPresent() && existingUser.get().getRole() != invite.getRole()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Invitation role does not match the existing account."));
        }
        if (existingUser.orElse(null) instanceof Agent agent
                && agent.getLandlord() != null
                && !agent.getLandlord().getId().equals(property.getLandlord().getId())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Agent is already linked to a different landlord."));
        }
        if (existingUser.orElse(null) instanceof Caretaker caretaker
                && caretaker.getEmployer() != null
                && !caretaker.getEmployer().getId().equals(property.getLandlord().getId())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Caretaker is already linked to a different landlord."));
        }
        if (existingUser.isPresent()
                && assignmentRepo.findFirstByUserIdAndPropertyIdAndActiveTrue(existingUser.get().getId(), property.getId()).isPresent()) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "User already has an active assignment to this property."));
        }
        if (invite.getRole() == UserRole.AGENT && property.getAgent() != null
                && existingUser.map(user -> !property.getAgent().getId().equals(user.getId())).orElse(true)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Property already has an assigned agent."));
        }
        if (invite.getRole() == UserRole.CARETAKER && property.getCaretaker() != null
                && existingUser.map(user -> !property.getCaretaker().getId().equals(user.getId())).orElse(true)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Property already has an assigned caretaker."));
        }

        User user = existingUser.orElseGet(() -> {
            String enc = passwordEncoder.encode(req.password());
            User created = switch (invite.getRole()) {
                case ADMIN -> Admin.builder().email(invite.getEmail()).passwordHash(enc).fullName(req.fullName()).phoneNumber(req.phoneNumber()).provider(AuthProvider.LOCAL).enabled(true).superAdmin(false).department("Property Staff").build();
                case AGENT -> Agent.builder().email(invite.getEmail()).passwordHash(enc).fullName(req.fullName()).phoneNumber(req.phoneNumber()).provider(AuthProvider.LOCAL).enabled(true).build();
                case CARETAKER -> Caretaker.builder().email(invite.getEmail()).passwordHash(enc).fullName(req.fullName()).phoneNumber(req.phoneNumber()).hireDate(LocalDate.now()).provider(AuthProvider.LOCAL).enabled(true).build();
                case LANDLORD -> Landlord.builder().email(invite.getEmail()).passwordHash(enc).fullName(req.fullName()).phoneNumber(req.phoneNumber()).provider(AuthProvider.LOCAL).enabled(true).build();
                default -> throw new IllegalStateException("Unsupported staff role: " + invite.getRole());
            };
            created.setInvitedById(invite.getInvitedBy());
            return userRepo.save(created);
        });

        if (user instanceof Agent agent) {
            agent.setLandlord(property.getLandlord());
            property.setAgent(agent);
            userRepo.save(agent);
            propertyRepo.save(property);
        } else if (user instanceof Caretaker caretaker) {
            caretaker.setEmployer(property.getLandlord());
            caretaker.setAssignedPropertyCode(property.getPropertyCode());
            property.setCaretaker(caretaker);
            userRepo.save(caretaker);
            propertyRepo.save(property);
        }

        assignmentRepo.save(StaffAssignment.builder()
                .userId(user.getId())
                .propertyId(invite.getPropertyId())
                .role(invite.getRole())
                .approvalLimitMinor(invite.getApprovalLimitMinor())
                .financialAuthority(invite.isFinancialAuthority())
                .canCompleteDeparture(invite.isCanCompleteDeparture())
                .expiresAt(Instant.now().plus(Duration.ofDays(365)))
                .active(true)
                .grantedBy(invite.getInvitedBy())
                .build());

        invite.setStatus("GRANTED");
        invitationRepo.save(invite);
        auditService.record("STAFF_INVITE", invite.getId(), "PENDING", "GRANTED", user.getId(), user.getRole(), invite.getPropertyId(), "Accepted invite", 0L);

        return ResponseEntity.ok(Map.of("userId", user.getId(), "role", invite.getRole(), "propertyId", invite.getPropertyId(), "status", "GRANTED"));
    }

    @Operation(summary = "Revoke a staff assignment")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping("/assignments/{assignmentId}/revoke")
    public ResponseEntity<?> revoke(@PathVariable UUID assignmentId, @RequestBody Map<String, String> body, @AuthenticationPrincipal Jwt jwt) {
        UUID actorId = authority.userId(jwt);
        var a = assignmentRepo.findById(assignmentId).orElse(null);
        if (a == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Assignment not found."));
        if (!a.isActive()) return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Assignment already revoked."));

        a.setActive(false);
        a.setRevokedBy(actorId);
        a.setRevokedAt(Instant.now());
        assignmentRepo.save(a);

        var property = propertyRepo.findById(a.getPropertyId()).orElse(null);
        if (property != null) {
            if (a.getRole() == UserRole.AGENT && property.getAgent() != null
                    && property.getAgent().getId().equals(a.getUserId())) {
                property.setAgent(null);
            }
            if (a.getRole() == UserRole.CARETAKER && property.getCaretaker() != null
                    && property.getCaretaker().getId().equals(a.getUserId())) {
                property.setCaretaker(null);
            }
            propertyRepo.save(property);
        }
        auditService.record("STAFF_ASSIGNMENT", a.getId(), "ACTIVE", "REVOKED", actorId, authority.role(jwt), a.getPropertyId(), body.getOrDefault("reason", "Revoked"), 0L);

        return ResponseEntity.ok(Map.of("status", "REVOKED", "note", "Reassign open visits, approvals, and repairs via /api/admin/audit."));
    }

    private String sha256(String input) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}