package com.projectx.projectx1.domain.dto;

import com.projectx.projectx1.dto.UserRole;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.util.Locale;

@Schema(description = "Payload for registering a new user")
public record RegisterRequest(

        @Schema(description = "Unique email address", example = "jane.doe@example.com")
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid email address")
        @Size(max = 150, message = "Email must not exceed 150 characters")
        String email,

        @Schema(
                description = "Strong password (8-72 chars, upper, lower, digit, special char)",
                example = "StrongP@ss123",
                format = "password"
        )
        @NotBlank(message = "Password is required")
        @Size(min = 8, max = 72, message = "Password must be between 8 and 72 characters")
        @Pattern(
                regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[@$!%*?&.#^_\\-])[A-Za-z\\d@$!%*?&.#^_\\-]+$",
                message = "Password must contain at least one uppercase letter, one lowercase letter, one number, and one special character"
        )
        String password,

        @Schema(description = "User's full name", example = "Jane Doe")
        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 120, message = "Full name must be between 2 and 120 characters")
        String fullName,

        @Schema(description = "Phone number in E.164 format", example = "+254700000000")
        @NotBlank(message = "Phone number is required")
        @Pattern(
                regexp = "^\\+[1-9]\\d{6,14}$",
                message = "Phone number must be in valid E.164 format (e.g., +254700000000)"
        )
        String phoneNumber,

        @Schema(description = "Role to register. ADMIN is forbidden on public signup.", example = "LANDLORD")
        @NotNull(message = "Role is required")
        UserRole role,

        @Schema(description = "Required when registering a TENANT", example = "B-12")
        @Size(max = 40, message = "Unit number must not exceed 40 characters")
        String unitNumber,

        @Schema(description = "Required when registering a CARETAKER", example = "PROP-001")
        @Size(max = 150, message = "Assigned property code must not exceed 150 characters")
        String assignedPropertyCode
) {
        /**
         * Compact constructor to normalize inputs before validation and persistence.
         */
        public RegisterRequest {
                if (email != null) {
                        email = email.trim().toLowerCase(Locale.ROOT);
                }
                if (fullName != null) {
                        fullName = fullName.trim();
                }
                if (phoneNumber != null) {
                        phoneNumber = phoneNumber.replaceAll("\\s+", "");
                }
                if (unitNumber != null) {
                        unitNumber = unitNumber.trim();
                }
                if (assignedPropertyCode != null) {
                        assignedPropertyCode = assignedPropertyCode.trim().toUpperCase(Locale.ROOT);
                }
        }

        /**
         * Cross-field validation: ensures role-specific fields are provided.
         */
        @AssertTrue(message = "Unit number is required when registering a TENANT")
        public boolean isUnitNumberValidForRole() {
                return role != UserRole.TENANT || (unitNumber != null && !unitNumber.isBlank());
        }

        @AssertTrue(message = "Assigned property code is required when registering a CARETAKER")
        public boolean isPropertyCodeValidForRole() {
                return role != UserRole.CARETAKER || (assignedPropertyCode != null && !assignedPropertyCode.isBlank());
        }

        /**
         * Prevents accidental password leakage in application logs.
         */
        @Override
        public String toString() {
                return "RegisterRequest[email=%s, password=[PROTECTED], fullName=%s, phoneNumber=%s, role=%s, unitNumber=%s, assignedPropertyCode=%s]"
                        .formatted(email, fullName, phoneNumber, role, unitNumber, assignedPropertyCode);
        }
}