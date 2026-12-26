package com.projectx.projectx1.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * Request payload carrying a Google ID token and optional desired role for Google authentication.
 */
@Schema(description = "Google OAuth2 ID token login/registration payload")
public record GoogleAuthRequest(
        @Schema(description = "Google ID token received from the client SDK")
        @NotBlank(message = "Google ID token is required")
        String idToken,

        @Schema(description = "Optional role for first-time registration (defaults to TENANT; ADMIN is forbidden)", example = "LANDLORD")
        UserRole role
) {
}