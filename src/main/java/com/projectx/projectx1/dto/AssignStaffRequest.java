package com.projectx.projectx1.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Request payload for assigning or registering a staff member on a property with optional agent details.
 */
@Schema(description = "Payload for a Landlord to register or assign a Caretaker or Agent to a property")
public record AssignStaffRequest(

        @Schema(description = "Staff member's email address", example = "agent.kamau@example.com")
        @NotBlank(message = "Email is required")
        @Email(message = "Email must be a valid email address")
        @Size(max = 150, message = "Email must not exceed 150 characters")
        String email,

        @Schema(description = "Staff member's full name (used when creating a new account)", example = "John Kamau")
        @NotBlank(message = "Full name is required")
        @Size(min = 2, max = 120, message = "Full name must be between 2 and 120 characters")
        String fullName,

        @Schema(description = "Phone number in E.164 format", example = "+254712345678")
        @NotBlank(message = "Phone number is required")
        @Pattern(
                regexp = "^\\+[1-9]\\d{6,14}$",
                message = "Phone number must be in valid E.164 format (e.g., +254712345678)"
        )
        String phoneNumber,

        @Schema(description = "Staff role to assign (must be AGENT or CARETAKER)", example = "AGENT")
        @NotNull(message = "Role is required")
        UserRole role,

        @Schema(description = "Optional: Agency name (for AGENT)", example = "Nairobi Prime Estates")
        @Size(max = 120, message = "Agency name must not exceed 120 characters")
        String agencyName,

        @Schema(description = "Optional: License number (for AGENT)", example = "EARB-2026-0412")
        @Size(max = 60, message = "License number must not exceed 60 characters")
        String licenseNumber,

        @Schema(description = "Optional: Commission rate percentage (for AGENT, e.g., 5.00)", example = "5.00")
        @DecimalMin(value = "0.00", message = "Commission rate cannot be negative")
        @DecimalMax(value = "100.00", message = "Commission rate cannot exceed 100%")
        @Digits(integer = 3, fraction = 2, message = "Commission rate must have at most 3 integer digits and 2 decimals")
        BigDecimal commissionRate
) {
    /**
     * Compact constructor to normalize inputs before validation.
     */
    public AssignStaffRequest {
        if (email != null) {
            email = email.trim().toLowerCase(Locale.ROOT);
        }
        if (fullName != null) {
            fullName = fullName.trim();
        }
        if (phoneNumber != null) {
            phoneNumber = phoneNumber.replaceAll("\\s+", "");
        }
        if (agencyName != null) {
            agencyName = agencyName.trim();
        }
        if (licenseNumber != null) {
            licenseNumber = licenseNumber.trim().toUpperCase(Locale.ROOT);
        }
    }

    /**
     * Cross-field validation: ensures only AGENT or CARETAKER can be assigned via this endpoint.
     */
    @AssertTrue(message = "Role must be either AGENT or CARETAKER")
    public boolean isValidStaffRole() {
        return role == UserRole.AGENT || role == UserRole.CARETAKER;
    }

    /**
     * Prevents accidental assignment of commission rates to Caretakers.
     */
    @AssertTrue(message = "Commission rate is only applicable for AGENT role")
    public boolean isCommissionValidForRole() {
        return commissionRate == null || role == UserRole.AGENT;
    }

    @AssertTrue(message = "Agency name is required for AGENT role")
    public boolean isAgencyNameValidForRole() {
        return role != UserRole.AGENT || (agencyName != null && !agencyName.isBlank());
    }

    @AssertTrue(message = "License number cannot be blank")
    public boolean isLicenseNumberValid() {
        return licenseNumber == null || !licenseNumber.isBlank();
    }
}