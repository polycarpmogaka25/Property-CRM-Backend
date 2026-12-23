package com.projectx.projectx1.dto;

import java.time.Instant;

public record AuthResponse(String token, Instant expiresAt, UserRole role) {
}
