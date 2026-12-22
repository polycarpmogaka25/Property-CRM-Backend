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
@Table(name = "refund_obligations")
@Getter
@Setter
@Builder @NoArgsConstructor
@AllArgsConstructor
public class RefundObligation {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Version private Long version;
    @Column(nullable = false) private UUID settlementId;
    @Column(nullable = false) private UUID propertyId;
    @Column(nullable = false) private UUID recipientId;
    @Column(nullable = false) private String maskedDestination;
    @Column(nullable = false) private long amountMinor;
    @Column(nullable = false) private UUID proposedBy;
    private UUID approvedBy;
    @Column(nullable = false, length = 30) private String status; // APPROVED, PAYOUT_PENDING, RECONCILING, PAID, CANCELLED_WITH_AUTHORITY
    @Column(nullable = false) private Instant createdAt;
}