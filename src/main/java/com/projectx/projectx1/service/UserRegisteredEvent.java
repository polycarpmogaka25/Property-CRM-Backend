package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UserRole;

/**
 * Domain event published when a new user account is registered to trigger post-commit notifications.
 */
public record UserRegisteredEvent(String email, String fullName, UserRole role) {
}
