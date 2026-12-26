package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents a payment exception case requiring manual review for mismatches, duplicates, timeouts, or late callbacks.
 */
@Entity
@Table(name = "reconciliation_cases")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReconciliationCase {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Version
    private Long version;
    private UUID paymentAttemptId;
    private UUID propertyId;
    private String checkoutRequestId;
    private String receiptNumber;
    private Long amountMinor;
    @Column(nullable = false, length = 120)
    private String issueType; // MISSING_RECEIPT, AMOUNT_MISMATCH, DUPLICATE_RECEIPT, UNKNOWN_CHECKOUT, LATE_AFTER_RELEASE
    @Column(nullable = false, length = 30)
    private String status;     // OPEN, MATCHED, CONFIRMED_FAILED, DUPLICATE, RETURNED
    private UUID resolvedBy;
    @Column(length = 500)
    private String resolutionNotes;
    @Column(nullable = false)
    private Instant dueAt;
    @Column(nullable = false)
    private Instant createdAt;
}