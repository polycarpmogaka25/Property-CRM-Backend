package com.projectx.projectx1.controller;


import module java.base;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import com.projectx.projectx1.AuthContext;
import com.projectx.projectx1.config.JwtService;
import com.projectx.projectx1.dto.*;
import com.projectx.projectx1.dto.entity.*;
import com.projectx.projectx1.dto.repo.PaymentRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.dto.response.UserProfileResponse;
import com.projectx.projectx1.service.AuditService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UsersController {

    private final JwtService jwtService;

    private final UserRepository userRepository;

    private final UnitRepository unitRepository;

    private final PaymentRepository paymentRepository;

    private final AuditService auditService;

    protected final PasswordEncoder passwordEncoder;

    @SecurityRequirements
    @Operation(summary = "Google Sign-In / Registration", description = "Verifies a Google ID token. Logs in existing users or registers new users automatically, returning a JWT.")
    @ApiResponses({
            @ApiResponse(responseCode = "200", description = "Authenticated successfully", content = @Content(schema = @Schema(implementation = AuthResponse.class))),
            @ApiResponse(responseCode = "401", description = "Invalid or expired Google ID token"),
            @ApiResponse(responseCode = "403", description = "Cannot register as ADMIN or account is disabled")
    })
    @PostMapping("/google")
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

            user = switch (assignedRole) {
                case AGENT -> Agent.builder()
                        .email(email)
                        .fullName(fullName)
                        .provider(AuthProvider.GOOGLE)
                        .enabled(true)
                        .build();
                case LANDLORD -> Landlord.builder()
                        .email(email)
                        .fullName(fullName)
                        .provider(AuthProvider.GOOGLE)
                        .enabled(true)
                        .build();
                case CARETAKER -> Caretaker.builder()
                        .email(email)
                        .fullName(fullName)
                        .provider(AuthProvider.GOOGLE)
                        .hireDate(LocalDate.now())
                        .enabled(true)
                        .build();
                case TENANT -> Tenant.builder()
                        .email(email)
                        .fullName(fullName)
                        .provider(AuthProvider.GOOGLE)
                        .enabled(true)
                        .build();
                case ADMIN -> throw new IllegalStateException("Handled above");
            };

            user = userRepository.save(user);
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
    @Operation(summary = "Register a user", description = "Publicly registers a user. Blocks ADMIN self-registration.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "User registered", content = @Content(schema = @Schema(implementation = RegisterResponse.class))),
            @ApiResponse(responseCode = "400", description = "Invalid role or email already exists"),
            @ApiResponse(responseCode = "403", description = "Cannot self-register as ADMIN")
    })
    @PostMapping("/register")
    public ResponseEntity<?> register( @Valid @RequestBody com.projectx.projectx1.domain.dto.RegisterRequest request) {
        if (request.role() != UserRole.TENANT) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Public registration is limited to TENANT accounts. Staff require an invitation."));
        }

        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Email is already registered."));
        }
        var email = request.email().trim().toLowerCase(Locale.ROOT);
        String encodedPassword = passwordEncoder.encode(request.password());

        User user = switch (request.role()) {
            case AGENT -> Agent.builder()
                    .email(email)
                    .passwordHash(encodedPassword)
                    .fullName(request.fullName())
                    .phoneNumber(request.phoneNumber())
                    .build();
            case LANDLORD -> Landlord.builder()
                    .email(email)
                    .passwordHash(encodedPassword)
                    .fullName(request.fullName())
                    .phoneNumber(request.phoneNumber())
                    .build();
            case TENANT -> Tenant.builder()
                    .email(email)
                    .passwordHash(encodedPassword)
                    .fullName(request.fullName())
                    .phoneNumber(request.phoneNumber())
                    .unitNumber(request.unitNumber())
                    .build();
            case CARETAKER -> Caretaker.builder()
                    .email(email)
                    .passwordHash(encodedPassword)
                    .fullName(request.fullName())
                    .phoneNumber(request.phoneNumber())
                    .assignedPropertyCode(request.assignedPropertyCode())
                    .hireDate(LocalDate.now())
                    .build();
            case ADMIN -> throw new IllegalStateException("Handled above");
        };
        user.setEnabled(true);
        User saved = userRepository.save(user);
        auditService.record("USER_REGISTRATION", saved.getId(), "NEW", "REGISTERED",
                saved.getId(), saved.getRole(), null, "Public tenant registration", 0L);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(new RegisterResponse(saved.getId(), saved.getEmail(), saved.getFullName(), saved.getRole()));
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
                                .findFirstByTenantIdAndUnitIdAndStatusOrderByPaidAtAsc(
                                        currentUser.id(), unit.getId(), PaymentStatus.COMPLETED)
                                .map(Payment::getPaidAt)
                                .orElse(null);

                        long yearsLived = moveInDate == null ? 0L : ChronoUnit.YEARS.between(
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
                    user.getPhoneNumber(),
                    reservation,
                    residence
            );
        });

        return ResponseEntity.ok(result);
    }

    // ADMIN only
    @PreAuthorize("hasRole('ADMIN')")
    @GetMapping
    public ResponseEntity<Map<String, String>> getAllUsers() {
        return ResponseEntity.ok(Map.of(
                "message", "Admin access granted: returning all users."
        ));
    }

    // ADMIN, LANDLORD, or CARETAKER
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD', 'CARETAKER')")
    @GetMapping("/tenants")
    public ResponseEntity<Map<String, String>> getTenants() {
        return ResponseEntity.ok(Map.of(
                "message", "Property management access granted: returning tenants."
        ));
    }

    // ADMIN or LANDLORD only
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @PostMapping("/caretakers")
    public ResponseEntity<Map<String, String>> assignCaretaker() {
        return ResponseEntity.ok(Map.of(
                "message", "Landlord/Admin access granted: caretaker assigned."
        ));
    }

    // TENANT only
    @PreAuthorize("hasRole('TENANT')")
    @GetMapping("/my-lease")
    public ResponseEntity<Map<String, String>> getMyLease(
            @AuthenticationPrincipal Jwt jwt) {
        return ResponseEntity.ok(Map.of(
                "message", "Tenant access granted: lease for " + jwt.getSubject()
        ));
    }

    // Only the property's OWN Landlord (or ADMIN) can assign staff
    @PreAuthorize("@propertyAccess.isLandlordOfProperty(authentication, #propertyId)")
    @PostMapping("/api/properties/{propertyId}/assign-staff")
    public ResponseEntity<?> assignStaff(@PathVariable UUID propertyId, @Valid @RequestBody AssignStaffRequest request) {
        return ResponseEntity.ok(Map.of(
                "message", "Staff assigned successfully"
        ));
    }

    // Only the Landlord, assigned Agent, or assigned Caretaker (or ADMIN) can manage units
    @PreAuthorize("@propertyAccess.canAccessProperty(authentication, #propertyId)")
    @GetMapping("/api/properties/{propertyId}/units")
    public ResponseEntity<?> listUnits(@PathVariable UUID propertyId) {
        return ResponseEntity.ok(Map.of(
                "message", "Staff assigned successfully"
        ));
    }

    // Shared visibility — only Tenant, assigned Agent, Landlord, or ADMIN
    @PreAuthorize("@propertyAccess.canViewPayment(authentication, #paymentId)")
    @GetMapping("/api/payments/{paymentId}")
    public ResponseEntity<?> getPayment(@PathVariable UUID paymentId) {
        return ResponseEntity.ok(Map.of(
                "message", "Staff assigned successfully"
        ));
    }

    private CurrentUser extractCurrentUser(Jwt jwt) {
        var id = UUID.fromString(Objects.requireNonNull(jwt.getSubject()));
        var email = jwt.getClaimAsString("email");
        var roles = jwt.getClaimAsStringList("roles");
        var role = UserRole.valueOf(roles.getFirst());
        return new CurrentUser(id, email, role);
    }
}