package com.projectx.projectx1.dto.entity;

import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.*;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.math.BigDecimal;
import java.util.Locale;

/**
 * Represents a property agent user linked to a landlord with agency, license, and commission details.
 */
@Entity
@Table(name = "agents")
@DiscriminatorValue("AGENT")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@SuperBuilder
@ToString(callSuper = true, exclude = "landlord")
public class Agent extends User {

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "landlord_id")
    private Landlord landlord;

    @NotBlank(message = "Agency name is required")
    @Column(length = 120)
    private String agencyName;

    @NotBlank(message = "License number is required")
    @Column(name = "license_number", length = 60)
    private String licenseNumber;

    @NotNull(message = "Commission rate is required")
    @DecimalMin(value = "0.00", message = "Commission rate must be between 0.00 and 100.00")
    @DecimalMax(value = "100.00", message = "Commission rate must be between 0.00 and 100.00")
    @Column(precision = 5, scale = 2)
    private BigDecimal commissionRate;

    @Override
    protected void onCreate() {
        setRole(UserRole.AGENT);
        agencyName = normalizeRequired(agencyName);
        licenseNumber = normalizeOptional(licenseNumber);
        super.onCreate();
    }

    @PreUpdate
    protected void normalizeProfile() {
        agencyName = normalizeRequired(agencyName);
        licenseNumber = normalizeOptional(licenseNumber);
    }

    private static String normalizeRequired(String value) {
        return value == null ? null : value.trim();
    }

    private static String normalizeOptional(String value) {
        return value == null || value.isBlank() ? null : value.trim().toUpperCase(Locale.ROOT);
    }
}