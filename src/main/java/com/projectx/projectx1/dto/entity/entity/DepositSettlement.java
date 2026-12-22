package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import jakarta.persistence.*;
import java.util.UUID;

@Entity
@Table(name = "deposit_settlements")
@Getter
@Setter
@Builder @NoArgsConstructor
@AllArgsConstructor
public class DepositSettlement {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Version private Long version;
    @Column(nullable = false, unique = true) private UUID noticeId;
    @Column(nullable = false) private UUID tenantId;
    @Column(nullable = false) private UUID unitId;
    @Column(nullable = false) private UUID propertyId;
    @Column(nullable = false) private long depositHeldMinor;
    @Column(nullable = false) private long approvedDeductionsMinor;
    @Column(nullable = false) private long disputedAmountMinor;
    @Column(nullable = false) private long reservedForPayoutMinor;
    @Column(nullable = false) private long refundedPaidMinor;
    @Column(nullable = false, length = 30) private String status; // CALCULATING, UNDER_REVIEW, PAYOUT_DUE, DISPUTED, SETTLED, BALANCE_TRANSFERRED
    @Column(nullable = false) private Instant createdAt;
}