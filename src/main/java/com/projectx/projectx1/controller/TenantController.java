package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.repo.TenantRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.service.AuthorityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Supports tenant onboarding with claim tokens and scoped lookup by government ID number.
 */
@RestController
@RequestMapping("/api/tenants")
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD', 'AGENT', 'CARETAKER')")
public class TenantController {

    private final TenantRepository tenants;
    private final UserRepository users;
    private final UnitRepository units;
    private final AuthorityService authority;

    @Operation(summary = "Onboard a tenant")
    @Transactional
    @PostMapping
    public ResponseEntity<?> create(@Valid @RequestBody CreateTenantRequest request,
                                    @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var idNumber = normalizeIdNumber(request.idNumber());
        if (tenants.existsByIdNumberIgnoreCase(idNumber)) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Tenant ID number is already in use."));
        }
        if (users.existsByEmailIgnoreCase(request.email())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Email is already registered."));
        }
        var invitedBy = users.findById(actorId).orElseThrow();
        var tenant = Tenant.builder()
                .email(request.email().trim().toLowerCase(Locale.ROOT))
                .fullName(request.fullName().trim())
                .phoneNumber(request.phoneNumber().trim())
                .idNumber(idNumber)
                .unitNumber(request.unitNumber() == null ? null : request.unitNumber().trim())
                .emergencyContact(request.emergencyContact())
                .invitedBy(invitedBy)
                .invitedById(actorId)
                .enabled(true)
                .build();
        var saved = tenants.saveAndFlush(tenant);
        var claimToken = newClaimToken();
        saved.setClaimTokenHash(hash(claimToken));
        saved.setClaimTokenExpiresAt(Instant.now().plus(Duration.ofDays(2)));
        saved = tenants.saveAndFlush(saved);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(Map.of("tenant", TenantResponse.from(saved), "claimToken", claimToken));
    }

    @Operation(summary = "Find a tenant by government ID number")
    @Transactional(readOnly = true)
    @GetMapping
    public ResponseEntity<?> findByIdNumber(@RequestParam String idNumber,
                                            @AuthenticationPrincipal Jwt jwt) {
        var tenant = tenants.findByIdNumberIgnoreCase(normalizeIdNumber(idNumber)).orElse(null);
        if (tenant == null) {
            return ResponseEntity.notFound().build();
        }
        var actorId = authority.userId(jwt);
        var actorRole = authority.role(jwt);
        if (actorRole != UserRole.ADMIN && units.findAllByReservedByTenantId(tenant.getId()).stream()
                .noneMatch(unit -> authority.hasPropertyAccess(actorId, actorRole, unit.getProperty()))) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Tenant is outside your property scope."));
        }
        return ResponseEntity.ok(TenantResponse.from(tenant));
    }

    private static String normalizeIdNumber(String value) {
        return value.trim().replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }

    private static String maskIdNumber(String value) {
        if (value == null || value.isBlank()) return null;
        var normalized = normalizeIdNumber(value);
        return "*".repeat(Math.max(0, normalized.length() - 4)) + normalized.substring(Math.max(0, normalized.length() - 4));
    }

    private static String newClaimToken() {
        var bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String token) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    @Schema(description = "Management-only tenant onboarding data")
    public record CreateTenantRequest(
            @NotBlank @Email @Size(max = 150) String email,
            @NotBlank @Size(min = 2, max = 120) String fullName,
            @NotBlank @Pattern(regexp = "^\\+[1-9]\\d{6,14}$") String phoneNumber,
            @NotBlank @Size(max = 50) String idNumber,
            @Size(max = 40) String unitNumber,
            @Size(max = 120) String emergencyContact) {

        @Override
        public String toString() {
            return "CreateTenantRequest[email=%s, fullName=%s, phoneNumber=%s, idNumber=[PROTECTED]]"
                    .formatted(email, fullName, phoneNumber);
        }
    }

    public record TenantResponse(UUID id, String email, String fullName, String idNumber,
                                 UUID invitedBy) {
        static TenantResponse from(Tenant tenant) {
            return new TenantResponse(tenant.getId(), tenant.getEmail(), tenant.getFullName(),
                    maskIdNumber(tenant.getIdNumber()), tenant.getInvitedBy() == null ? null : tenant.getInvitedBy().getId());
        }

        @Override
        public String toString() {
            return "TenantResponse[id=%s, email=%s, fullName=%s, idNumber=[PROTECTED], invitedBy=%s]"
                    .formatted(id, email, fullName, invitedBy);
        }
    }
}
