package com.projectx.projectx1.controller;


import module java.base;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.projectx.projectx1.AuthContext;
import com.projectx.projectx1.config.JwtService;
import com.projectx.projectx1.domain.dto.RegisterRequest;
import com.projectx.projectx1.dto.*;
import com.projectx.projectx1.dto.entity.*;
import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.AgentRepository;
import com.projectx.projectx1.dto.repo.TenantRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.dto.response.UserProfileResponse;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.UserRegisteredEvent;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

/**
 * Handles user registration, local and Google authentication, profile management, and role account endpoints.
 */
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UsersController {

    protected final PasswordEncoder passwordEncoder;

    private final JwtService jwtService;

    private final UserRepository userRepository;

    private final UnitRepository unitRepository;

    private final PaymentAttemptRepository paymentRepository;

    private final AuditService auditService;

    private final AgentRepository agentRepository;

    private final TenantRepository tenantRepository;

    private final ApplicationEventPublisher eventPublisher;

    @SecurityRequirements
    @Operation(summary = "Google Sign-In / Registration", description = "Verifies a Google ID token. Logs in existing users or registers new users automatically, returning a JWT.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Authenticated successfully", content = @Content(schema = @Schema(implementation = AuthResponse.class))),
            @ApiResponse(responseCode = "401", description = "Invalid or expired Google ID token"),
            @ApiResponse(responseCode = "403", description = "Cannot register as ADMIN or account is disabled")
    })
    @PostMapping("/google")
    @Transactional
    public ResponseEntity<?> googleAuth(@Valid @RequestBody GoogleAuthRequest request, @Value("${google.oauth.client-id}") String googleClientId) {

        GoogleIdToken.Payload payload;
        try {
            var verifier = new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), GsonFactory.getDefaultInstance())
                    .setAudience(List.of(googleClientId))
                    .build();

            GoogleIdToken idToken = verifier.verify(request.idToken());
            if (idToken == null) {
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Invalid or expired Google ID token."));
            }
            payload = idToken.getPayload();
        } catch (Exception e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Google token verification failed."));
        }

        if (!Boolean.TRUE.equals(payload.getEmailVerified())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Google email is not verified."));
        }

        var email = payload.getEmail().trim().toLowerCase(Locale.ROOT);
        var googleSub = payload.getSubject();
        var fullName = (String) payload.get("name");

        var existingUser = userRepository.findByEmailIgnoreCase(email);
        User user;

        if (existingUser.isPresent()) {
            user = existingUser.get();
            if (!user.isEnabled()) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Account is disabled."));
            }
        } else {
            UserRole assignedRole = request.role() != null ? request.role() : UserRole.TENANT;
            if (assignedRole != UserRole.TENANT) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Public Google registration is limited to TENANT accounts."));
            }

            user = Tenant.builder()
                    .email(email)
                    .fullName(fullName)
                    .provider(AuthProvider.GOOGLE)
                    .enabled(true)
                    .build();

            user = userRepository.save(user);
            eventPublisher.publishEvent(new UserRegisteredEvent(user.getEmail(), user.getFullName(), user.getRole()));
        }

        var authResponse = jwtService.generateToken(user.getId(), user.getEmail(), user.getRole());
        return ResponseEntity.ok(authResponse);
    }


    @SecurityRequirements
    @Operation(summary = "User login", description = "Authenticates a user by email and password and returns a JWT token.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Login successful", content = @Content(schema = @Schema(implementation = AuthResponse.class))),
            @ApiResponse(responseCode = "401", description = "Invalid email or password", content = @Content),
            @ApiResponse(responseCode = "403", description = "Account is disabled", content = @Content)
    })
    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody LoginRequest request) {

        var userOpt = userRepository.findByEmailIgnoreCase(request.email());

        if (userOpt.isEmpty()) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid email or password."));
        }

        var user = userOpt.get();

        if (!user.isEnabled()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Account is disabled."));
        }

        if (user.getPasswordHash() == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "This account uses Google Sign-In. Please log in with Google."));
        }

        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid email or password."));
        }

        var authResponse = jwtService.generateToken(user.getId(), user.getEmail(), user.getRole());
        return ResponseEntity.ok(authResponse);
    }

    @SecurityRequirements
    @Operation(summary = "Register a tenant", description = "Public registration is limited to TENANT accounts.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "User registered", content = @Content(schema = @Schema(implementation = RegisterResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid role or email already exists"),
            @ApiResponse(responseCode = "403", description = "Cannot self-register as ADMIN")
    })
    @PostMapping("/register")
    @Transactional
    public ResponseEntity<?> register(@Valid @RequestBody RegisterRequest request) {

        if (request.role() != UserRole.TENANT) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Public registration is limited to TENANT accounts."));
        }
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Email is already registered."));
        }
        var email = request.email().trim().toLowerCase(Locale.ROOT);

        var encodedPassword = passwordEncoder.encode(request.password());

        var user = switch (request.role()) {
            case TENANT -> Tenant.builder()
                    .email(email)
                    .passwordHash(encodedPassword)
                    .fullName(request.fullName())
                    .phoneNumber(request.phoneNumber())
                    .unitNumber(request.unitNumber())
                    .build();
            default -> throw new IllegalStateException("Public registration role validation was bypassed.");
        };
        user.setEnabled(true);
        User saved = userRepository.save(user);
        eventPublisher.publishEvent(new UserRegisteredEvent(saved.getEmail(), saved.getFullName(), saved.getRole()));
        auditService.record("USER_REGISTRATION", saved.getId(), "NEW", "REGISTERED",
                saved.getId(), saved.getRole(), null, "Public tenant registration", 0L);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new RegisterResponse(saved.getId(), saved.getEmail(), saved.getFullName(), saved.getRole()));
    }

    @SecurityRequirements
    @Operation(summary = "Claim a management-created tenant account")
    @PostMapping("/claim-tenant")
    @Transactional
    public ResponseEntity<?> claimTenant(@Valid @RequestBody TenantClaimRequest request) {
        var existing = userRepository.findByEmailIgnoreCase(request.email()).orElse(null);
        if (!(existing instanceof Tenant tenant)) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "No management-created tenant account was found for this email."));
        }
        if (!tenant.isEnabled()) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Account is disabled."));
        }
        if (tenant.getPasswordHash() != null) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Tenant account has already been claimed."));
        }
        if (tenant.getClaimTokenHash() == null || tenant.getClaimTokenExpiresAt() == null
                || !tenant.getClaimTokenExpiresAt().isAfter(Instant.now())
                || !constantTimeEquals(tenant.getClaimTokenHash(), sha256(request.claimToken()))) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Claim token is invalid or expired."));
        }

        tenant.setPasswordHash(passwordEncoder.encode(request.password()));
        tenant.setProvider(AuthProvider.LOCAL);
        tenant.setConsentAcceptedAt(Instant.now());
        tenant.setConsentVersion(request.consentVersion().trim());
        tenant.setClaimTokenHash(null);
        tenant.setClaimTokenExpiresAt(null);
        var saved = userRepository.save(tenant);
        auditService.record("TENANT_ACCOUNT_CLAIM", saved.getId(), "INVITED", "CLAIMED",
                saved.getId(), UserRole.TENANT, null, "Tenant accepted consent " + tenant.getConsentVersion(), 0L);
        return ResponseEntity.ok(new RegisterResponse(saved.getId(), saved.getEmail(), saved.getFullName(), saved.getRole()));
    }

    private static String sha256(String value) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable.", exception);
        }
    }

    private static boolean constantTimeEquals(String left, String right) {
        return MessageDigest.isEqual(left.getBytes(StandardCharsets.US_ASCII),
                right.getBytes(StandardCharsets.US_ASCII));
    }

    @PatchMapping("/me/role-profile")
    @Transactional
    public ResponseEntity<?> updateRoleProfile(@Valid @RequestBody RoleProfileUpdateRequest request,
                                               @AuthenticationPrincipal Jwt jwt) {
        var user = userRepository.findById(UUID.fromString(Objects.requireNonNull(jwt.getSubject())))
                .orElseThrow(() -> new IllegalArgumentException("User not found."));
        if (request.fullName() != null) user.setFullName(request.fullName().trim());
        if (request.phoneNumber() != null) user.setPhoneNumber(request.phoneNumber().replaceAll("\\s+", ""));

        if (user instanceof Agent agent) {
            if (request.agencyName() != null) agent.setAgencyName(request.agencyName().trim());
            if (request.licenseNumber() != null) {
                var license = request.licenseNumber().isBlank() ? null
                        : request.licenseNumber().trim().toUpperCase(Locale.ROOT);
                if (license == null) {
                    return ResponseEntity.badRequest()
                            .body(Map.of("error", "Agent license number cannot be blank."));
                }
                if (license != null && agentRepository.existsByLicenseNumberIgnoreCaseAndIdNot(license, agent.getId())) {
                    return ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(Map.of("error", "License number is already registered."));
                }
                agent.setLicenseNumber(license);
            }
            if (request.commissionRate() != null) agent.setCommissionRate(request.commissionRate());
            userRepository.save(agent);
        } else if (user instanceof Landlord landlord) {
            if (request.taxPin() != null) landlord.setTaxPin(request.taxPin().trim().toUpperCase(Locale.ROOT));
            if (request.payoutAccount() != null) landlord.setPayoutAccount(request.payoutAccount().trim());
            if (request.companyName() != null) landlord.setCompanyName(request.companyName().isBlank()
                    ? null : request.companyName().trim());
            userRepository.save(landlord);
        } else if (user instanceof Tenant tenant) {
            if (request.idNumber() != null) {
                var idNumber = request.idNumber().trim().replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
                if (tenantRepository.existsByIdNumberIgnoreCaseAndIdNot(idNumber, tenant.getId())) {
                    return ResponseEntity.status(HttpStatus.CONFLICT)
                            .body(Map.of("error", "Tenant ID number is already in use."));
                }
                tenant.setIdNumber(idNumber);
            }
            userRepository.save(tenant);
        } else if (user instanceof Caretaker caretaker) {
            if (request.hireDate() != null) caretaker.setHireDate(request.hireDate());
            userRepository.save(caretaker);
        } else {
            userRepository.save(user);
        }
        var response = new LinkedHashMap<String, Object>();
        response.put("id", user.getId());
        response.put("role", user.getRole());
        response.put("fullName", user.getFullName());
        if (user instanceof Landlord landlord) response.put("displayName", landlord.getDisplayName());
        return ResponseEntity.ok(response);
    }

    @GetMapping("/me")
    @Transactional(readOnly = true)
    public ResponseEntity<UserProfileResponse> getProfile(@AuthenticationPrincipal Jwt jwt) {
        var currentUser = extractCurrentUser(jwt);

        var result = ScopedValue.where(AuthContext.CURRENT_USER, currentUser).call(() -> {
            var user = userRepository.findById(currentUser.id())
                    .orElseThrow(() -> new IllegalArgumentException("User not found."));

            UserProfileResponse.ReservationInfo reservation = null;
            UserProfileResponse.ResidenceInfo residence = null;

            if (currentUser.role() == UserRole.TENANT) {
                var unit = unitRepository.findFirstByReservedByTenantIdOrderByUpdatedAtDesc(currentUser.id())
                        .orElse(null);
                if (unit != null) {
                    var property = unit.getProperty();
                    if (unit.getStatus() == UnitStatus.RESERVED) {
                        reservation = new UserProfileResponse.ReservationInfo(
                                unit.getId(),
                                unit.getUnitNumber(),
                                property != null ? property.getId() : null,
                                property != null ? property.getName() : null,
                                unit.getReservedUntil()
                        );
                    } else if (unit.getStatus() == UnitStatus.OCCUPIED) {
                        var agent = property != null ? property.getAgent() : null;
                        var moveInDate = paymentRepository
                                .findFirstByTenantIdAndUnitIdAndStatusOrderByIdDesc(
                                        currentUser.id(), unit.getId(), PaymentStatus.COMPLETED)
                                .map(PaymentAttempt::getPaidAt)
                                .orElse(null);

                        var yearsLived = moveInDate == null ? 0L : ChronoUnit.YEARS.between(
                                moveInDate.atZone(ZoneOffset.UTC).toLocalDate(),
                                LocalDate.now(ZoneOffset.UTC));
                        residence = new UserProfileResponse.ResidenceInfo(
                                unit.getId(), unit.getUnitNumber(), unit.getStatus(),
                                property != null ? property.getId() : null,
                                property != null ? property.getName() : null,
                                agent != null ? agent.getFullName() : null,
                                agent != null ? agent.getPhoneNumber() : null,
                                moveInDate, yearsLived);
                    }
                }
            }

            return new UserProfileResponse(
                    user.getId(),
                    user.getEmail(),
                    user.getRole(),
                    user.getFullName(),
                    user instanceof Landlord landlord ? landlord.getDisplayName() : user.getFullName(),
                    user.getPhoneNumber(),
                    reservation,
                    residence
            );
        });

        return ResponseEntity.ok(result);
    }


    private CurrentUser extractCurrentUser(Jwt jwt) {
        var id = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        var email = jwt.getClaimAsString("email");
        var roles = jwt.getClaimAsStringList("roles");
        var role = UserRole.valueOf(roles.getFirst());
        return new CurrentUser(id, email, role);
    }

    public record RoleProfileUpdateRequest(
            @Size(min = 2, max = 120) String fullName,
            @Pattern(regexp = "^\\+[1-9]\\d{6,14}$") String phoneNumber,
            @Size(max = 120) String agencyName,
            @Size(max = 60) String licenseNumber,
            @DecimalMin("0.00") @DecimalMax("100.00") @Digits(integer = 3, fraction = 2) BigDecimal commissionRate,
            @Size(max = 120) String companyName,
            @Size(max = 60) String taxPin,
            @Size(max = 100) String payoutAccount,
            @Size(max = 50) String idNumber,
            LocalDate hireDate) {

        @AssertTrue(message = "Agency name cannot be blank")
        public boolean isAgencyNameValid() {
            return agencyName == null || !agencyName.isBlank();
        }

        @AssertTrue(message = "Tax PIN and payout account cannot be blank")
        public boolean areLandlordDetailsValid() {
            return (taxPin == null || !taxPin.isBlank())
                    && (payoutAccount == null || !payoutAccount.isBlank());
        }

        @AssertTrue(message = "Agent license number cannot be blank")
        public boolean isLicenseNumberValid() {
            return licenseNumber == null || !licenseNumber.isBlank();
        }

        @Override
        public String toString() {
            return "RoleProfileUpdateRequest[fullName=%s, phoneNumber=%s, agencyName=%s, licenseNumber=[PROTECTED], commissionRate=%s, companyName=%s, taxPin=[PROTECTED], payoutAccount=[PROTECTED], idNumber=[PROTECTED], hireDate=%s]"
                    .formatted(fullName, phoneNumber, agencyName, commissionRate, companyName, hireDate);
        }
    }

    public record TenantClaimRequest(
            @NotBlank @Email @Size(max = 150) String email,
            @NotBlank String claimToken,
            @NotBlank @Size(min = 8, max = 72) String password,
            @NotBlank @Size(max = 40) String consentVersion
    ) {
        @Override
        public String toString() {
            return "TenantClaimRequest[email=%s, claimToken=[PROTECTED], password=[PROTECTED], consentVersion=%s]"
                    .formatted(email, consentVersion);
        }
    }
}