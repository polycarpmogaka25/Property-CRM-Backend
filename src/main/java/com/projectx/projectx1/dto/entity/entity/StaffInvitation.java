package com.projectx.projectx1.dto.entity.entity;

import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Stores a hashed, expiring invitation for onboarding a property-scoped staff member with proposed authority.
 */
@Entity
@Table(name = "staff_invitations")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@ToString(exclude = {"tokenHash", "licenseNumber", "taxPin", "payoutAccount"})
public class StaffInvitation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private String email;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;
    @Column(nullable = false)
    private UUID propertyId;
    @Column(nullable = false)
    private long approvalLimitMinor;
    @Column(nullable = false)
    private boolean financialAuthority;
    @Column(nullable = false)
    private boolean canCompleteDeparture;
    @Column(nullable = false, unique = true, length = 64)
    private String tokenHash;
    @Column(nullable = false)
    private Instant expiresAt;
    @Column(nullable = false)
    private UUID invitedBy;
    @Column(nullable = false, length = 20)
    private String status; // PENDING, GRANTED, REVOKED, EXPIRED

    @Column(length = 120)
    private String agencyName;

    @Column(length = 60)
    private String licenseNumber;

    @Column(precision = 5, scale = 2)
    private BigDecimal commissionRate;

    @Column(length = 120)
    private String companyName;

    @Column(length = 60)
    private String taxPin;

    @Column(length = 100)
    private String payoutAccount;

    private LocalDate hireDate;
}