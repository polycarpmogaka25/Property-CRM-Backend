package com.projectx.projectx1.dto.repo;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Table;
import lombok.Builder;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "reconciliation_cases")
@Getter
@Setter
@Builder @NoArgsConstructor
@AllArgsConstructor
public class ReconciliationCase {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Version private Long version;
    private UUID paymentAttemptId;
    private UUID propertyId;
    private String checkoutRequestId;
    private String receiptNumber;
    private Long amountMinor;
    @Column(nullable = false, length = 120) private String issueType; // MISSING_RECEIPT, AMOUNT_MISMATCH, DUPLICATE_RECEIPT, UNKNOWN_CHECKOUT, LATE_AFTER_RELEASE
    @Column(nullable = false, length = 30) private String status;     // OPEN, MATCHED, CONFIRMED_FAILED, DUPLICATE, RETURNED
    private UUID resolvedBy;
    @Column(length = 500) private String resolutionNotes;
    @Column(nullable = false) private Instant dueAt;
    @Column(nullable = false) private Instant createdAt;
}