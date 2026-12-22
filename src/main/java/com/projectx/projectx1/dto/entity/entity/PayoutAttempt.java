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
@Table(name = "payout_attempts")
@Getter
@Setter
@Builder @NoArgsConstructor
@AllArgsConstructor
public class PayoutAttempt {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(nullable = false) private UUID obligationId;
    @Column(nullable = false, unique = true, length = 100) private String executionReference;
    private String providerReceipt;
    @Column(nullable = false, length = 25) private String status; // PENDING, COMPLETED, FAILED, RECONCILING
    private String failureReason;
    @Column(nullable = false) private Instant createdAt;
}