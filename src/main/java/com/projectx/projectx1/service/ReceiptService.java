package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.entity.Property;
import com.projectx.projectx1.dto.entity.Unit;
import com.projectx.projectx1.dto.entity.User;
import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import com.projectx.projectx1.dto.entity.entity.Receipt;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.ReceiptRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Issues, retrieves, renders, and tracks delivery status for payment receipts.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReceiptService {

    private static final DateTimeFormatter RECEIPT_DATE_FORMAT =
            DateTimeFormatter.ofPattern("yyyyMMdd").withZone(ZoneOffset.UTC);

    private final ReceiptRepository receipts;
    private final PaymentAttemptRepository payments;
    private final UserRepository users;
    private final UnitRepository units;
    private final AuditService audit;
    private final ReceiptPdfGenerator pdfGenerator;

    @Transactional
    public Receipt issueReceiptForPayment(UUID paymentAttemptId, Instant overrideTransactionTime) {
        Optional<Receipt> existing = receipts.findByPaymentAttemptId(paymentAttemptId);
        if (existing.isPresent()) {
            return existing.get();
        }

        PaymentAttempt payment = payments.findById(paymentAttemptId)
                .orElseThrow(() -> new IllegalArgumentException("Payment attempt not found: " + paymentAttemptId));
        if (!"COMPLETED".equals(payment.getStatus())) {
            throw new IllegalStateException("Receipt can only be issued for COMPLETED payments (current status: "
                    + payment.getStatus() + ").");
        }

        User payer = users.findById(payment.getTenantId()).orElse(null);
        Unit unit = units.findById(payment.getUnitId()).orElse(null);
        Property property = unit == null ? null : unit.getProperty();

        Instant now = Instant.now();
        Instant txTime = overrideTransactionTime != null
                ? overrideTransactionTime
                : (payment.getTransactionTime() != null
                ? payment.getTransactionTime()
                : (payment.getPaidAt() != null ? payment.getPaidAt() : now));

        String receiptNumber = generateReceiptNumber(txTime);
        String fullName = payer != null && payer.getFullName() != null && !payer.getFullName().isBlank()
                ? payer.getFullName().trim()
                : "Valued Customer";
        String email = payer != null && payer.getEmail() != null ? payer.getEmail().trim() : "";
        String phone = payment.getPhoneMsisdn() != null && !payment.getPhoneMsisdn().isBlank()
                ? payment.getPhoneMsisdn().trim()
                : (payer != null ? payer.getPhoneNumber() : null);

        Receipt receipt = Receipt.builder()
                .receiptNumber(receiptNumber)
                .paymentAttemptId(payment.getId())
                .tenantId(payment.getTenantId())
                .unitId(payment.getUnitId())
                .propertyId(payment.getPropertyId())
                .invoiceId(payment.getInvoiceId())
                .fullName(fullName)
                .email(email)
                .phoneMsisdn(phone)
                .mpesaReceiptNumber(payment.getMpesaReceiptNumber())
                .directReference(payment.getDirectReference())
                .checkoutRequestId(payment.getCheckoutRequestId())
                .idempotencyKey(payment.getIdempotencyKey())
                .paymentMethod(payment.getMethod())
                .purpose(payment.getPurpose())
                .amountMinor(payment.getAmountMinor())
                .currency(payment.getCurrency())
                .propertyName(property != null ? property.getName() : null)
                .propertyCode(property != null ? property.getPropertyCode() : null)
                .propertyLocation(property != null ? property.getLocation() : null)
                .unitNumber(unit != null ? unit.getUnitNumber() : null)
                .providerDescription(payment.getProviderDesc())
                .transactionTime(txTime)
                .issuedAt(now)
                .emailStatus("PENDING")
                .emailRecipient(email.isEmpty() ? null : email)
                .build();

        try {
            Receipt saved = receipts.saveAndFlush(receipt);
            audit.record("RECEIPT", saved.getId(), null, "ISSUED",
                    payment.getTenantId(), null, payment.getPropertyId(),
                    "Receipt " + saved.getReceiptNumber() + " issued for payment " + payment.getId(),
                    saved.getVersion());
            return saved;
        } catch (DataIntegrityViolationException ex) {
            return receipts.findByPaymentAttemptId(paymentAttemptId).orElseThrow(() -> ex);
        }
    }

    @Transactional
    public Receipt recordEmailStatus(UUID receiptId, String status, String recipient, Instant emailedAt) {
        Receipt receipt = receipts.findById(receiptId)
                .orElseThrow(() -> new IllegalArgumentException("Receipt not found: " + receiptId));
        String prior = receipt.getEmailStatus();
        receipt.setEmailStatus(status);
        if (recipient != null && !recipient.isBlank()) {
            receipt.setEmailRecipient(recipient.trim());
        }
        if (emailedAt != null) {
            receipt.setEmailedAt(emailedAt);
        }
        Receipt saved = receipts.save(receipt);
        audit.record("RECEIPT", saved.getId(), prior, status,
                saved.getTenantId(), null, saved.getPropertyId(),
                "Receipt email status=" + status + (recipient != null ? " to=" + recipient : ""),
                saved.getVersion());
        return saved;
    }

    public byte[] generatePdf(Receipt receipt) {
        return pdfGenerator.generate(receipt);
    }

    public String buildAttachmentFilename(Receipt receipt) {
        String safeNumber = receipt.getReceiptNumber() == null
                ? receipt.getId().toString()
                : receipt.getReceiptNumber().replaceAll("[^A-Za-z0-9._-]", "_");
        return "receipt-" + safeNumber + ".pdf";
    }

    private String generateReceiptNumber(Instant timestamp) {
        String datePart = RECEIPT_DATE_FORMAT.format(timestamp);
        String randomPart = UUID.randomUUID().toString().replace("-", "").substring(0, 8).toUpperCase(Locale.ROOT);
        return "RCT-" + datePart + "-" + randomPart;
    }
}
