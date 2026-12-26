package com.projectx.projectx1.config;

import com.projectx.projectx1.dto.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;

import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for {@link JwtService} token generation and {@link DeadlinePolicy} calculations.
 */
class JwtAndPolicyTest {

    @Test
    void jwtServiceGeneratesTokenWithClaimsAndExpiry() {
        JwtEncoder encoder = mock(JwtEncoder.class);
        Jwt encoded = Jwt.withTokenValue("signed-token")
                .header("alg", "HS256")
                .subject(UUID.randomUUID().toString())
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(3600))
                .build();
        when(encoder.encode(any(JwtEncoderParameters.class))).thenReturn(encoded);
        JwtService service = new JwtService(encoder, "https://issuer.test", 60);

        var response = service.generateToken(UUID.randomUUID(), "user@example.com", UserRole.TENANT);

        assertEquals("signed-token", response.token());
        assertEquals(UserRole.TENANT, response.role());
        assertNotNull(response.expiresAt());
        verify(encoder).encode(any(JwtEncoderParameters.class));
    }

    @Test
    void jwtServiceRejectsInvalidConfigurationAndClaims() {
        JwtEncoder encoder = mock(JwtEncoder.class);
        assertThrows(IllegalArgumentException.class,
                () -> new JwtService(encoder, "", 60));
        assertThrows(IllegalArgumentException.class,
                () -> new JwtService(encoder, "issuer", 0));

        JwtService service = new JwtService(encoder, "issuer", 60);
        assertThrows(NullPointerException.class,
                () -> service.generateToken(null, "user@example.com", UserRole.TENANT));
        assertThrows(NullPointerException.class,
                () -> service.generateToken(UUID.randomUUID(), null, UserRole.TENANT));
    }

    @Test
    void viewingDeadlineUsesEarlierOfWindowAndAppointment() {
        Instant now = Instant.parse("2026-01-01T10:00:00Z");
        assertEquals(Instant.parse("2026-01-02T10:00:00Z"),
                DeadlinePolicy.viewingConfirmationDeadline(now, Instant.parse("2026-01-05T10:00:00Z")));
        assertEquals(Instant.parse("2026-01-01T16:00:00Z"),
                DeadlinePolicy.viewingConfirmationDeadline(now, Instant.parse("2026-01-01T16:00:00Z")));
    }
}
