package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Records an individual refund payout execution attempt linked to a refund obligation and unique reference.
 */
@Entity
@Table(name = "payout_attempts")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PayoutAttempt {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID obligationId;
    @Column(nullable = false, unique = true, length = 100)
    private String executionReference;
    private String providerReceipt;
    @Column(nullable = false, length = 25)
    private String status; // PENDING, COMPLETED, FAILED, RECONCILING
    private String failureReason;
    private UUID executedBy;
    @Column(nullable = false)
    private Instant createdAt;
}