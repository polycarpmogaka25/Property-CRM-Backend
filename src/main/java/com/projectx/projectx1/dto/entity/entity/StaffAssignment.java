package com.projectx.projectx1.dto.entity.entity;

import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Grants a user time-bound, property-scoped permissions including financial approval limits and departure clearance.
 */
@Entity
@Table(name = "staff_assignments", indexes = @Index(name = "idx_staff_prop", columnList = "userId, propertyId"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StaffAssignment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID userId;
    @Column(nullable = false)
    private UUID propertyId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private UserRole role;
    @Column(nullable = false)
    private long approvalLimitMinor;
    @Column(nullable = false)
    private boolean financialAuthority;
    @Column(nullable = false)
    private boolean canCompleteDeparture;
    @Column(nullable = false)
    private Instant expiresAt;
    @Column(nullable = false)
    private boolean active;
    @Column(nullable = false)
    private UUID grantedBy;
    private UUID revokedBy;
    private Instant revokedAt;
}