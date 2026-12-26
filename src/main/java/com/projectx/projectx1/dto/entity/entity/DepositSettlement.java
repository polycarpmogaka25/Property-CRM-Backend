package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Tracks deposit held, approved deductions, disputed amounts, reserved refunds, and payout settlement status.
 */
@Entity
@Table(name = "deposit_settlements")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DepositSettlement {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Version
    private Long version;
    @Column(nullable = false, unique = true)
    private UUID noticeId;
    @Column(nullable = false)
    private UUID tenantId;
    @Column(nullable = false)
    private UUID unitId;
    @Column(nullable = false)
    private UUID propertyId;
    @Column(nullable = false)
    private long depositHeldMinor;
    @Column(nullable = false)
    private long approvedDeductionsMinor;
    @Column(nullable = false)
    private long disputedAmountMinor;
    @Column(nullable = false)
    private long reservedForPayoutMinor;
    @Column(nullable = false)
    private long refundedPaidMinor;
    @Column(nullable = false, length = 30)
    private String status; // CALCULATING, UNDER_REVIEW, PAYOUT_DUE, DISPUTED, SETTLED, BALANCE_TRANSFERRED
    @Column(nullable = false)
    private Instant createdAt;
}