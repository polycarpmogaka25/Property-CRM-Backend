package com.projectx.projectx1.dto;


import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.Locale;

/**
 * Request payload containing email and password credentials for local authentication.
 */
@Schema(description = "Credentials required to authenticate a user")
public record LoginRequest(

        @Schema(description = "Registered email address", example = "jane.doe@example.com")
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid email address")
        @Size(max = 150, message = "Email must not exceed 150 characters")
        String email,

        @Schema(description = "Account password", example = "StrongP@ss123", format = "password")
        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        String password
) {

    public LoginRequest {
        if (email != null) {
            email = email.trim().toLowerCase(Locale.ROOT);
        }
    }


    @Override
    public String toString() {
        return "LoginRequest[email=%s, password=[PROTECTED]]".formatted(email);
    }
}