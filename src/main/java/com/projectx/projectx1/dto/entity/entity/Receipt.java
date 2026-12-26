package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Immutable snapshot of a verified payment issued as an official receipt.
 */
@Entity
@Table(name = "receipts", indexes = {
        @Index(name = "idx_receipt_number", columnList = "receiptNumber", unique = true),
        @Index(name = "idx_receipt_payment_attempt", columnList = "paymentAttemptId", unique = true),
        @Index(name = "idx_receipt_tenant", columnList = "tenantId"),
        @Index(name = "idx_receipt_mpesa_number", columnList = "mpesaReceiptNumber")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Receipt {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Version
    private Long version;

    @Column(nullable = false, unique = true, length = 60)
    private String receiptNumber;

    @Column(nullable = false, unique = true)
    private UUID paymentAttemptId;

    @Column(nullable = false)
    private UUID tenantId;

    @Column(nullable = false)
    private UUID unitId;

    @Column(nullable = false)
    private UUID propertyId;

    @Column(nullable = false)
    private UUID invoiceId;

    @Column(nullable = false, length = 120)
    private String fullName;

    @Column(nullable = false, length = 150)
    private String email;

    @Column(length = 25)
    private String phoneMsisdn;

    @Column(length = 100)
    private String mpesaReceiptNumber;

    @Column(length = 100)
    private String directReference;

    @Column(length = 100)
    private String checkoutRequestId;

    @Column(nullable = false, length = 100)
    private String idempotencyKey;

    @Column(nullable = false, length = 20)
    private String paymentMethod;

    @Column(nullable = false, length = 30)
    private String purpose;

    @Column(nullable = false)
    private long amountMinor;

    @Column(nullable = false, length = 3)
    private String currency;

    @Column(length = 150)
    private String propertyName;

    @Column(length = 30)
    private String propertyCode;

    @Column(length = 200)
    private String propertyLocation;

    @Column(length = 40)
    private String unitNumber;

    @Column(length = 255)
    private String providerDescription;

    @Column(nullable = false)
    private Instant transactionTime;

    @Column(nullable = false, updatable = false)
    private Instant issuedAt;

    @Column(nullable = false, length = 20)
    @Builder.Default
    private String emailStatus = "PENDING"; // PENDING, SENT, SKIPPED, FAILED

    @Column(length = 150)
    private String emailRecipient;

    private Instant emailedAt;

    @PrePersist
    protected void onCreate() {
        if (this.issuedAt == null) {
            this.issuedAt = Instant.now();
        }
        if (this.transactionTime == null) {
            this.transactionTime = this.issuedAt;
        }
        if (this.emailStatus == null) {
            this.emailStatus = "PENDING";
        }
    }
}
