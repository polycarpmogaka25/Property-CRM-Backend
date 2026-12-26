package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Records an idempotent payment attempt including M-Pesa STK Push state, receipt reference, and verification metadata.
 */
@Entity
@Table(name = "payment_attempts", indexes = {
        @Index(name = "idx_pa_checkout", columnList = "checkoutRequestId"),
        @Index(name = "idx_pa_tenant", columnList = "tenantId")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentAttempt {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Version
    private Long version;
    @Column(nullable = false, unique = true, length = 100)
    private String idempotencyKey;
    @Column(nullable = false, length = 64)
    private String requestHash;
    @Column(nullable = false)
    private UUID tenantId;
    @Column(nullable = false)
    private UUID unitId;
    @Column(nullable = false)
    private UUID propertyId;
    @Column(nullable = false)
    private UUID invoiceId;
    @Column(nullable = false, length = 20)
    private String purpose; // MOVE_IN_DEPOSIT, MOVE_IN_RENT, MONTHLY_RENT, UTILITY
    @Column(nullable = false, length = 20)
    private String method;  // MPESA, BANK_TRANSFER, CHEQUE
    @Column(nullable = false)
    private long amountMinor;
    @Column(nullable = false, length = 3)
    private String currency;
    @Column(length = 20)
    private String phoneMsisdn;
    @Column(unique = true, length = 100)
    private String checkoutRequestId;
    @Column(unique = true, length = 100)
    private String mpesaReceiptNumber;
    @Column(unique = true, length = 100)
    private String directReference;
    @Column(nullable = false, length = 35)
    private String status; // INITIATED, PENDING, VERIFYING, COMPLETED, FAILED, CANCELLED, EXPIRED, TRANSFERRED_TO_RECONCILIATION
    private String providerDesc;
    private UUID verifiedBy;
    private Instant transactionTime;
    private Instant paidAt;
    @Column(nullable = false)
    private Instant createdAt;
}