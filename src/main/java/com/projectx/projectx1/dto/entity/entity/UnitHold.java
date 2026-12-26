package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Tracks a temporary reservation hold placed on a unit for a tenant prior to payment and lease conversion.
 */
@Entity
@Table(name = "unit_holds")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UnitHold {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Version
    private Long version;
    @Column(nullable = false)
    private UUID unitId;
    @Column(nullable = false)
    private UUID propertyId;
    @Column(nullable = false)
    private UUID tenantId;
    @Column(nullable = false)
    private UUID approvedBy;
    @Column(nullable = false, length = 30)
    private String status; // ACTIVE, AWAITING_PAYMENT, PAYMENT_CHECK, CONVERTED, RELEASED, CANCELLED, EXPIRED
    @Column(nullable = false)
    private Instant expiresAt;
    private String releaseReason;
    @Column(nullable = false)
    private Instant createdAt;
}