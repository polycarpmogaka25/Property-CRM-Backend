package com.projectx.projectx1.controller;

import com.projectx.projectx1.config.JwtService;
import com.projectx.projectx1.domain.dto.RegisterRequest;
import com.projectx.projectx1.dto.AuthResponse;
import com.projectx.projectx1.dto.LoginRequest;
import com.projectx.projectx1.dto.RegisterResponse;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.repo.*;
import com.projectx.projectx1.dto.response.UserProfileResponse;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.UserRegisteredEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class UsersControllerTest {

    private PasswordEncoder passwordEncoder;
    private JwtService jwtService;
    private UserRepository userRepository;
    private UnitRepository unitRepository;
    private PaymentAttemptRepository paymentRepository;
    private AuditService auditService;
    private AgentRepository agentRepository;
    private TenantRepository tenantRepository;
    private ApplicationEventPublisher eventPublisher;
    private UsersController controller;

    @BeforeEach
    void setUp() {
        passwordEncoder = mock(PasswordEncoder.class);
        jwtService = mock(JwtService.class);
        userRepository = mock(UserRepository.class);
        unitRepository = mock(UnitRepository.class);
        paymentRepository = mock(PaymentAttemptRepository.class);
        auditService = mock(AuditService.class);
        agentRepository = mock(AgentRepository.class);
        tenantRepository = mock(TenantRepository.class);
        eventPublisher = mock(ApplicationEventPublisher.class);
        controller = new UsersController(passwordEncoder, jwtService, userRepository, unitRepository,
                paymentRepository, auditService, agentRepository, tenantRepository, eventPublisher);
    }

    @Test
    void loginHandlesInvalidDisabledGoogleOnlyAndSuccess() {
        var user = Tenant.builder().id(UUID.randomUUID()).email("t@x.com").fullName("Tenant")
                .role(UserRole.TENANT).passwordHash("hashed").enabled(true).build();
        when(userRepository.findByEmailIgnoreCase("missing@x.com")).thenReturn(Optional.empty());
        assertEquals(401, controller.login(new LoginRequest("missing@x.com", "pw")).getStatusCode().value());

        user.setEnabled(false);
        when(userRepository.findByEmailIgnoreCase("t@x.com")).thenReturn(Optional.of(user));
        assertEquals(403, controller.login(new LoginRequest("t@x.com", "pw")).getStatusCode().value());

        user.setEnabled(true);
        user.setPasswordHash(null);
        assertEquals(401, controller.login(new LoginRequest("t@x.com", "pw")).getStatusCode().value());

        user.setPasswordHash("hashed");
        when(passwordEncoder.matches("secret", "hashed")).thenReturn(true);
        var expected = new AuthResponse("jwt-token", Instant.now().plusSeconds(3600), UserRole.TENANT);
        when(jwtService.generateToken(user.getId(), "t@x.com", UserRole.TENANT)).thenReturn(expected);
        var ok = controller.login(new LoginRequest("t@x.com", "secret"));
        assertEquals(200, ok.getStatusCode().value());
        assertEquals(expected, ok.getBody());
    }

    @Test
    void registerEnforcesTenantOnlyAndPublishesEvent() {
        assertEquals(403, controller.register(new RegisterRequest(
                "admin@x.com", "Password123!", "Admin", "+254712345678", UserRole.ADMIN, null, null)).getStatusCode().value());

        when(userRepository.existsByEmailIgnoreCase("t@x.com")).thenReturn(false);
        when(passwordEncoder.encode("Password123!")).thenReturn("encoded");
        when(userRepository.save(any(Tenant.class))).thenAnswer(inv -> {
            Tenant t = inv.getArgument(0);
            t.setId(UUID.randomUUID());
            return t;
        });

        var res = controller.register(new RegisterRequest(
                "t@x.com", "Password123!", "Jane Tenant", "+254712345678", UserRole.TENANT, "A-1", null));
        assertEquals(201, res.getStatusCode().value());
        var body = (RegisterResponse) res.getBody();
        assertEquals(UserRole.TENANT, body.role());
        verify(eventPublisher).publishEvent((Object) new UserRegisteredEvent("t@x.com", "Jane Tenant", UserRole.TENANT));
    }

    @Test
    void claimTenantValidatesTokenAndActivatesAccount() throws Exception {
        String rawToken = "secret-claim-token";
        String tokenHash = HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-256").digest(rawToken.getBytes(StandardCharsets.UTF_8)));
        var tenant = Tenant.builder().id(UUID.randomUUID()).email("t@x.com").fullName("Jane")
                .role(UserRole.TENANT).enabled(true).claimTokenHash(tokenHash)
                .claimTokenExpiresAt(Instant.now().plusSeconds(3600)).build();

        when(userRepository.findByEmailIgnoreCase("t@x.com")).thenReturn(Optional.of(tenant));
        when(passwordEncoder.encode("NewPassword123")).thenReturn("hashed-new");
        when(userRepository.save(tenant)).thenReturn(tenant);

        assertEquals(409, controller.claimTenant(new UsersController.TenantClaimRequest(
                "t@x.com", "wrong-token", "NewPassword123", "v1")).getStatusCode().value());

        var ok = controller.claimTenant(new UsersController.TenantClaimRequest(
                "t@x.com", rawToken, "NewPassword123", "v1"));
        assertEquals(200, ok.getStatusCode().value());
        assertEquals("hashed-new", tenant.getPasswordHash());
        assertNull(tenant.getClaimTokenHash());
    }

    @Test
    void getProfileReturnsTenantReservationInfo() {
        var userId = UUID.randomUUID();
        var tenant = Tenant.builder().id(userId).email("t@x.com").fullName("Jane").role(UserRole.TENANT).build();
        var unit = mock(Unit.class);
        when(unit.getId()).thenReturn(UUID.randomUUID());
        when(unit.getUnitNumber()).thenReturn("B-12");
        when(unit.getStatus()).thenReturn(UnitStatus.RESERVED);
        when(unit.getReservedUntil()).thenReturn(Instant.now().plusSeconds(1800));
        var jwt = mock(Jwt.class);
        when(jwt.getSubject()).thenReturn(userId.toString());
        when(jwt.getClaimAsString("email")).thenReturn("t@x.com");
        when(jwt.getClaimAsStringList("roles")).thenReturn(List.of("TENANT"));
        when(userRepository.findById(userId)).thenReturn(Optional.of(tenant));
        when(unitRepository.findFirstByReservedByTenantIdOrderByUpdatedAtDesc(userId)).thenReturn(Optional.of(unit));

        var res = controller.getProfile(jwt);

        assertEquals(200, res.getStatusCode().value());
        UserProfileResponse profile = res.getBody();
        assertNotNull(profile.reservation());
        assertEquals("B-12", profile.reservation().unitNumber());
    }
}
