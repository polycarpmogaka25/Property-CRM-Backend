package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents an approved tenant deposit refund obligation awaiting dual-controlled payout execution.
 */
@Entity
@Table(name = "refund_obligations")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RefundObligation {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Version
    private Long version;
    @Column(nullable = false)
    private UUID settlementId;
    @Column(nullable = false)
    private UUID propertyId;
    @Column(nullable = false)
    private UUID recipientId;
    @Column(nullable = false)
    private String maskedDestination;
    @Column(nullable = false)
    private long amountMinor;
    @Column(nullable = false)
    private UUID proposedBy;
    private UUID approvedBy;
    @Column(nullable = false, length = 30)
    private String status; // APPROVED, PAYOUT_PENDING, RECONCILING, PAID, CANCELLED_WITH_AUTHORITY
    @Column(nullable = false)
    private Instant createdAt;
}