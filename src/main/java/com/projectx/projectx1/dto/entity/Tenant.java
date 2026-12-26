package com.projectx.projectx1.dto.entity;

import module java.base;
import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.DiscriminatorValue;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.validation.constraints.Size;
import lombok.*;
import lombok.experimental.SuperBuilder;

import java.util.Locale;

/**
 * Represents a tenant user with identification, emergency contact, onboarding claim token, and lease dates.
 */
@Entity
@Table(name = "tenants", indexes = @Index(name = "idx_tenant_id_number", columnList = "id_number", unique = true))
@DiscriminatorValue("TENANT")
@Getter
@Setter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@SuperBuilder
@ToString(callSuper = true, exclude = {"idNumber"})
public class Tenant extends User {

    @Column(length = 40)
    private String unitNumber;

    @Column(name = "id_number", length = 50)
    private String idNumber;

    @Column(length = 120)
    private String emergencyContact;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "invited_by")
    private User invitedBy;

    @Column(name = "consent_accepted_at")
    private Instant consentAcceptedAt;

    @Size(max = 40)
    @Column(name = "consent_version", length = 40)
    private String consentVersion;

    @Column(name = "claim_token_hash", length = 64)
    private String claimTokenHash;

    @Column(name = "claim_token_expires_at")
    private Instant claimTokenExpiresAt;

    private LocalDate leaseStartDate;
    private LocalDate leaseEndDate;

    @Override
    protected void onCreate() {
        setRole(UserRole.TENANT);
        normalizeIdNumber();
        super.onCreate();
    }

    @jakarta.persistence.PreUpdate
    protected void normalizeIdNumber() {
        idNumber = idNumber == null || idNumber.isBlank()
                ? null
                : idNumber.trim().replaceAll("\\s+", "").toUpperCase(Locale.ROOT);
    }
}