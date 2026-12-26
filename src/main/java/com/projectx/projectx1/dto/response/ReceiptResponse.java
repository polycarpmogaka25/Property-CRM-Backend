package com.projectx.projectx1.dto.response;

import com.projectx.projectx1.dto.entity.entity.Receipt;

import java.time.Instant;
import java.util.UUID;

/**
 * Response projection exposing payment receipt details, transaction metadata, and email delivery status.
 */
public record ReceiptResponse(
        UUID id,
        String receiptNumber,
        UUID paymentAttemptId,
        UUID tenantId,
        UUID unitId,
        UUID propertyId,
        UUID invoiceId,
        String fullName,
        String email,
        String phoneMsisdn,
        String mpesaReceiptNumber,
        String directReference,
        String checkoutRequestId,
        String idempotencyKey,
        String paymentMethod,
        String purpose,
        long amountMinor,
        String currency,
        String propertyName,
        String propertyCode,
        String propertyLocation,
        String unitNumber,
        String providerDescription,
        Instant transactionTime,
        Instant issuedAt,
        String emailStatus,
        String emailRecipient,
        Instant emailedAt
) {
    public static ReceiptResponse from(Receipt r) {
        return new ReceiptResponse(
                r.getId(),
                r.getReceiptNumber(),
                r.getPaymentAttemptId(),
                r.getTenantId(),
                r.getUnitId(),
                r.getPropertyId(),
                r.getInvoiceId(),
                r.getFullName(),
                r.getEmail(),
                r.getPhoneMsisdn(),
                r.getMpesaReceiptNumber(),
                r.getDirectReference(),
                r.getCheckoutRequestId(),
                r.getIdempotencyKey(),
                r.getPaymentMethod(),
                r.getPurpose(),
                r.getAmountMinor(),
                r.getCurrency(),
                r.getPropertyName(),
                r.getPropertyCode(),
                r.getPropertyLocation(),
                r.getUnitNumber(),
                r.getProviderDescription(),
                r.getTransactionTime(),
                r.getIssuedAt(),
                r.getEmailStatus(),
                r.getEmailRecipient(),
                r.getEmailedAt()
        );
    }
}
