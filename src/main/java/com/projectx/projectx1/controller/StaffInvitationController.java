package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.AuthProvider;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Admin;
import com.projectx.projectx1.dto.entity.Agent;
import com.projectx.projectx1.dto.entity.Caretaker;
import com.projectx.projectx1.dto.entity.Landlord;
import com.projectx.projectx1.dto.entity.entity.StaffAssignment;
import com.projectx.projectx1.dto.entity.entity.StaffInvitation;
import com.projectx.projectx1.dto.repo.PropertyRepository;
import com.projectx.projectx1.dto.repo.AgentRepository;
import com.projectx.projectx1.dto.repo.MaintenanceTicketRepository;
import com.projectx.projectx1.dto.repo.StaffAssignmentRepository;
import com.projectx.projectx1.dto.repo.StaffInvitationRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.dto.repo.ViewingAppointmentRepository;
import com.projectx.projectx1.dto.ViewingStatus;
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
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.*;
import java.math.BigDecimal;

/**
 * Manages property-scoped staff invitations, acceptance onboarding, and access revocation.
 */
@RestController
@RequestMapping("/api/invitations")
@RequiredArgsConstructor
@Tag(name = "Staff Access", description = "Staff provisioning and revocation")
public class StaffInvitationController {

    private final StaffInvitationRepository invitationRepo;

    private final StaffAssignmentRepository assignmentRepo;

    private final PropertyRepository propertyRepo;

    private final UserRepository userRepo;

    private final AgentRepository agentRepo;

    private final ViewingAppointmentRepository viewingRepo;

    private final MaintenanceTicketRepository maintenanceRepo;

    private final PasswordEncoder passwordEncoder;

    private final AuthorityService authority;

    private final AuditService auditService;

    @Operation(summary = "Invite staff member scoped to a property")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping
    public ResponseEntity<?> invite(@Valid @RequestBody InviteRequest req, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var actorRole = authority.role(jwt);

        if (req.role() == UserRole.TENANT) {
            return ResponseEntity.badRequest().body(Map.of("error", "Use public registration for TENANT accounts."));
        }
        if (actorRole != UserRole.ADMIN && req.role() == UserRole.ADMIN) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Cannot elevate to ADMIN."));
        }

        var property = propertyRepo.findById(req.propertyId()).orElse(null);
        if (property == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Property not found."));
        if (!authority.hasPropertyAccess(actorId, actorRole, property)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Out-of-scope property assignment."));
        }

        var rawBytes = new byte[24];
        new SecureRandom().nextBytes(rawBytes);
        var rawToken = Base64.getUrlEncoder().withoutPadding().encodeToString(rawBytes);

        var saved = invitationRepo.save(StaffInvitation.builder()
                .email(req.email().trim().toLowerCase(Locale.ROOT))
                .role(req.role())
                .propertyId(req.propertyId())
                .approvalLimitMinor(req.approvalLimitMinor())
                .financialAuthority(req.financialAuthority())
                .canCompleteDeparture(req.canCompleteDeparture())
                .agencyName(req.agencyName())
                .licenseNumber(req.licenseNumber())
                .commissionRate(req.commissionRate())
                .companyName(req.companyName())
                .taxPin(req.taxPin())
                .payoutAccount(req.payoutAccount())
                .hireDate(req.hireDate())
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
        if (invite.getRole() == UserRole.AGENT && invite.getLicenseNumber() != null
                && agentRepo.existsByLicenseNumberIgnoreCase(invite.getLicenseNumber())
                && existingUser.filter(Agent.class::isInstance)
                .map(Agent.class::cast)
                .filter(agent -> invite.getLicenseNumber().equalsIgnoreCase(agent.getLicenseNumber()))
                .isEmpty()) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "License number is already registered."));
        }
        if (invite.getRole() == UserRole.AGENT && property.getAgent() != null
                && existingUser.map(user -> !property.getAgent().getId().equals(user.getId())).orElse(true)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Property already has an assigned agent."));
        }
        if (invite.getRole() == UserRole.CARETAKER && property.getCaretaker() != null
                && existingUser.map(user -> !property.getCaretaker().getId().equals(user.getId())).orElse(true)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Property already has an assigned caretaker."));
        }

        var user = existingUser.orElseGet(() -> {
            var enc = passwordEncoder.encode(req.password());
            var created = switch (invite.getRole()) {
                case ADMIN ->
                        Admin.builder().email(invite.getEmail()).passwordHash(enc).fullName(req.fullName()).phoneNumber(req.phoneNumber()).provider(AuthProvider.LOCAL).enabled(true).superAdmin(false).department("Property Staff").build();
                case AGENT ->
                        Agent.builder().email(invite.getEmail()).passwordHash(enc).fullName(req.fullName()).phoneNumber(req.phoneNumber())
                                .agencyName(invite.getAgencyName()).licenseNumber(invite.getLicenseNumber())
                                .commissionRate(invite.getCommissionRate()).provider(AuthProvider.LOCAL).enabled(true).build();
                case CARETAKER ->
                        Caretaker.builder().email(invite.getEmail()).passwordHash(enc).fullName(req.fullName()).phoneNumber(req.phoneNumber())
                                .hireDate(invite.getHireDate()).provider(AuthProvider.LOCAL).enabled(true).build();
                case LANDLORD ->
                        Landlord.builder().email(invite.getEmail()).passwordHash(enc).fullName(req.fullName()).phoneNumber(req.phoneNumber())
                                .companyName(invite.getCompanyName()).taxPin(invite.getTaxPin())
                                .payoutAccount(invite.getPayoutAccount()).provider(AuthProvider.LOCAL).enabled(true).build();
                default -> throw new IllegalStateException("Unsupported staff role: " + invite.getRole());
            };
            created.setInvitedById(invite.getInvitedBy());
            return userRepo.save(created);
        });

        if (user instanceof Agent agent) {
            if (invite.getAgencyName() != null) agent.setAgencyName(invite.getAgencyName());
            if (invite.getLicenseNumber() != null) agent.setLicenseNumber(invite.getLicenseNumber());
            if (invite.getCommissionRate() != null) agent.setCommissionRate(invite.getCommissionRate());
            agent.setLandlord(property.getLandlord());
            property.setAgent(agent);
            userRepo.save(agent);
            propertyRepo.save(property);
        } else if (user instanceof Caretaker caretaker) {
            propertyRepo.findFirstByCaretakerId(caretaker.getId())
                    .filter(previous -> !previous.getId().equals(property.getId()))
                    .ifPresent(previous -> {
                        previous.setCaretaker(null);
                        previous.setListed(false);
                        propertyRepo.save(previous);
                    });
            caretaker.setEmployer(property.getLandlord());
            caretaker.setProperty(property);
            caretaker.setAssignedPropertyCode(property.getPropertyCode());
            property.setCaretaker(caretaker);
            userRepo.save(caretaker);
            propertyRepo.save(property);
        } else if (user instanceof Landlord landlord) {
            if (invite.getTaxPin() != null) landlord.setTaxPin(invite.getTaxPin());
            if (invite.getPayoutAccount() != null) landlord.setPayoutAccount(invite.getPayoutAccount());
            if (invite.getCompanyName() != null) landlord.setCompanyName(invite.getCompanyName());
            userRepo.save(landlord);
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
        if (a == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Assignment not found."));
        if (!a.isActive())
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Assignment already revoked."));

        var property = propertyRepo.findById(a.getPropertyId()).orElse(null);
        if (property == null)
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Assignment property no longer exists."));
        if (!authority.hasPropertyAccess(actorId, authority.role(jwt), property)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Assignment is outside your property scope."));
        }
        boolean linkedToListedProperty = a.getRole() == UserRole.AGENT
                ? propertyRepo.existsByAgentIdAndListedTrue(a.getUserId())
                : a.getRole() == UserRole.CARETAKER
                && propertyRepo.existsByCaretakerIdAndListedTrue(a.getUserId());
        if (linkedToListedProperty) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Reassign this staff member from all listed properties before revoking access."));
        }
        var openViewingStatuses = List.of(ViewingStatus.PENDING, ViewingStatus.CONFIRMED);
        boolean hasOpenViewings = viewingRepo.existsByHostIdAndStatusIn(a.getUserId(), openViewingStatuses)
                || (a.getRole() == UserRole.AGENT
                && viewingRepo.existsByPropertyAgentIdAndStatusIn(a.getUserId(), openViewingStatuses))
                || (a.getRole() == UserRole.CARETAKER
                && viewingRepo.existsByPropertyCaretakerIdAndStatusIn(a.getUserId(), openViewingStatuses));
        if (hasOpenViewings || maintenanceRepo.existsByAssignedToAndStatusIn(a.getUserId(),
                List.of("OPEN", "IN_PROGRESS", "RESOLVED"))) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Reassign or close open viewings and maintenance tickets before revoking access."));
        }

        a.setActive(false);
        a.setRevokedBy(actorId);
        a.setRevokedAt(Instant.now());
        assignmentRepo.save(a);

        if (property != null) {
            if (a.getRole() == UserRole.AGENT && property.getAgent() != null
                    && property.getAgent().getId().equals(a.getUserId())) {
                property.setAgent(null);
            }
            if (a.getRole() == UserRole.CARETAKER && property.getCaretaker() != null
                    && property.getCaretaker().getId().equals(a.getUserId())) {
                property.setCaretaker(null);
                userRepo.findById(a.getUserId())
                        .filter(Caretaker.class::isInstance)
                        .map(Caretaker.class::cast)
                        .filter(caretaker -> property.getId().equals(caretaker.getProperty() == null
                                ? null : caretaker.getProperty().getId()))
                        .ifPresent(caretaker -> {
                            caretaker.setProperty(null);
                            caretaker.setAssignedPropertyCode(null);
                            userRepo.save(caretaker);
                        });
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

    public record InviteRequest(
            @Email @NotBlank String email,
            @NotNull UserRole role,
            @NotNull UUID propertyId,
            @PositiveOrZero long approvalLimitMinor,
            boolean financialAuthority,
            boolean canCompleteDeparture,
            @NotNull @Future Instant expiresAt,
            @Size(max = 120) String agencyName,
            @Size(max = 60) String licenseNumber,
            @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal commissionRate,
            @Size(max = 120) String companyName,
            @Size(max = 60) String taxPin,
            @Size(max = 100) String payoutAccount,
            LocalDate hireDate
    ) {
        @AssertTrue(message = "Agency, license, and commission details are required when inviting an AGENT")
        public boolean isAgentDetailsValid() {
            return role != UserRole.AGENT
                    || (agencyName != null && !agencyName.isBlank()
                    && licenseNumber != null && !licenseNumber.isBlank()
                    && commissionRate != null);
        }

        @AssertTrue(message = "Tax PIN and payout account are required when inviting a LANDLORD")
        public boolean isLandlordDetailsValid() {
            return role != UserRole.LANDLORD
                    || (taxPin != null && !taxPin.isBlank() && payoutAccount != null && !payoutAccount.isBlank());
        }

        @AssertTrue(message = "License number cannot be blank")
        public boolean isLicenseNumberValid() {
            return role != UserRole.AGENT || (licenseNumber != null && !licenseNumber.isBlank());
        }

        @AssertTrue(message = "Agent profile fields are only applicable to AGENT role")
        public boolean areAgentFieldsValidForRole() {
            return role == UserRole.AGENT
                    || (licenseNumber == null && commissionRate == null && (agencyName == null || agencyName.isBlank()));
        }

        public InviteRequest {
            if (agencyName != null) agencyName = agencyName.trim();
            if (licenseNumber != null) licenseNumber = licenseNumber.trim().toUpperCase(Locale.ROOT);
            if (taxPin != null) taxPin = taxPin.trim().toUpperCase(Locale.ROOT);
            if (payoutAccount != null) payoutAccount = payoutAccount.trim();
            if (companyName != null) companyName = companyName.trim();
        }

        @Override
        public String toString() {
            return "InviteRequest[email=%s, role=%s, propertyId=%s, agencyName=%s, licenseNumber=[PROTECTED], commissionRate=%s, companyName=%s, taxPin=[PROTECTED], payoutAccount=[PROTECTED]]"
                    .formatted(email, role, propertyId, agencyName, commissionRate, companyName);
        }
    }

    public record AcceptInviteRequest(
            @NotBlank String token,
            @NotBlank String fullName,
            @Pattern(regexp = "^\\+[1-9]\\d{6,14}$") String phoneNumber,
            @NotBlank @Size(min = 10) String password
    ) {
    }
}