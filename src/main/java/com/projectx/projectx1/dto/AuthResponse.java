package com.projectx.projectx1.dto;

import java.time.Instant;

/**
 * Response payload containing the issued JWT access token, expiration timestamp, and user role.
 */
public record AuthResponse(String token, Instant expiresAt, UserRole role) {
}
