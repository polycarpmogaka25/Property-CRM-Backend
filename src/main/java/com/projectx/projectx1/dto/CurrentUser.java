package com.projectx.projectx1.dto;

import java.util.UUID;

/**
 * Lightweight representation of the authenticated user stored in AuthContext for request scoping.
 */
public record CurrentUser(UUID id, String email, UserRole role) {
}
