package com.projectx.projectx1.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.UUID;

@Schema(description = "Response returned after successful user registration")
public record RegisterResponse(
        UUID id,
        String email,
        String fullName,
        UserRole role
) {
}