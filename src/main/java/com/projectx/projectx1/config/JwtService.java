package com.projectx.projectx1.config;

import com.projectx.projectx1.dto.AuthResponse;
import com.projectx.projectx1.dto.UserRole;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

@Service
public class JwtService {

    private final JwtEncoder jwtEncoder;
    private final String issuer;
    private final Duration expiry;

    public JwtService(
            JwtEncoder jwtEncoder,
            @Value("${jwt.issuer}") String issuer,
            @Value("${jwt.expiry-minutes:60}") long expiryMinutes) {

        if (expiryMinutes <= 0) {
            throw new IllegalArgumentException(
                    "JWT expiryMinutes must be greater than zero");
        }

        if (issuer == null || issuer.isBlank()) {
            throw new IllegalArgumentException(
                    "JWT issuer must not be empty");
        }

        this.jwtEncoder = Objects.requireNonNull(jwtEncoder);
        this.issuer = issuer;
        this.expiry = Duration.ofMinutes(expiryMinutes);
    }

    public AuthResponse generateToken(
            UUID userId, String email, UserRole role) {

        Objects.requireNonNull(userId, "User ID is required");
        Objects.requireNonNull(email, "Email is required");
        Objects.requireNonNull(role, "User role is required");

        var now = Instant.now();
        var expiresAt = now.plus(expiry);

        var claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(now)
                .expiresAt(expiresAt)
                .subject(userId.toString())
                .id(UUID.randomUUID().toString())
                .claim("email", email)
                .claim("roles", List.of(role.name()))
                .build();

        var header = JwsHeader.with(MacAlgorithm.HS256)
                .build();

        var token = jwtEncoder.encode(
                JwtEncoderParameters.from(header, claims)
        ).getTokenValue();

        return new AuthResponse(token, expiresAt, role);
    }
}