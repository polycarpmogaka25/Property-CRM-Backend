package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UserRole;

public record UserRegisteredEvent(String email, String fullName, UserRole role) {
}
