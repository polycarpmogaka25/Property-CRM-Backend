package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import com.projectx.projectx1.dto.entity.entity.Receipt;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.ReceiptRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.response.ReceiptResponse;
import com.projectx.projectx1.service.AuthorityService;
import com.projectx.projectx1.service.ReceiptEmailNotification;
import com.projectx.projectx1.service.ReceiptService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Provides endpoints to list, retrieve, download as PDF, and email payment receipts with ownership checks.
 */
@RestController
@RequestMapping("/api/receipts")
@RequiredArgsConstructor
@Tag(name = "Receipts", description = "Payment receipt viewing, PDF download, and email attachment sharing")
public class ReceiptController {

    private final ReceiptRepository receipts;
    private final PaymentAttemptRepository payments;
    private final UnitRepository units;
    private final AuthorityService authority;
    private final ReceiptService receiptService;
    private final ReceiptEmailNotification receiptEmailNotification;

    @Operation(summary = "List own receipts (tenant) or all receipts (admin)")
    @Transactional(readOnly = true)
    @GetMapping
    public ResponseEntity<List<ReceiptResponse>> list(@AuthenticationPrincipal Jwt jwt, Authentication auth) {
        UUID userId = authority.userId(jwt);
        List<Receipt> items = authority.isAdmin(auth)
                ? receipts.findAllByOrderByIssuedAtDesc()
                : receipts.findByTenantIdOrderByIssuedAtDesc(userId);
        return ResponseEntity.ok(items.stream().map(ReceiptResponse::from).toList());
    }

    @Operation(summary = "Get a single receipt by ID with strict ownership check")
    @Transactional(readOnly = true)
    @GetMapping("/{receiptId}")
    public ResponseEntity<?> getOne(@PathVariable UUID receiptId,
                                    @AuthenticationPrincipal Jwt jwt,
                                    Authentication auth) {
        Receipt receipt = receipts.findById(receiptId).orElse(null);
        if (receipt == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Receipt not found."));
        }
        if (!canAccess(receipt.getTenantId(), receipt.getUnitId(), jwt, auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
        }
        return ResponseEntity.ok(ReceiptResponse.from(receipt));
    }

    @Operation(summary = "Get receipt for a payment (auto-issues if payment is COMPLETED and receipt is missing)")
    @GetMapping("/by-payment/{paymentId}")
    public ResponseEntity<?> getByPayment(@PathVariable UUID paymentId,
                                          @AuthenticationPrincipal Jwt jwt,
                                          Authentication auth) {
        PaymentAttempt payment = payments.findById(paymentId).orElse(null);
        if (payment == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Payment not found."));
        }
        if (!canAccess(payment.getTenantId(), payment.getUnitId(), jwt, auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
        }
        if (!"COMPLETED".equals(payment.getStatus())) {
            return ResponseEntity.status(HttpStatus.CONFLICT)
                    .body(Map.of("error", "Receipt is only available for COMPLETED payments (" + payment.getStatus() + ")."));
        }
        Receipt receipt = receiptService.issueReceiptForPayment(payment.getId(), payment.getTransactionTime());
        return ResponseEntity.ok(ReceiptResponse.from(receipt));
    }

    @Operation(summary = "Download payment receipt as a PDF attachment")
    @Transactional(readOnly = true)
    @GetMapping("/{receiptId}/download")
    public ResponseEntity<?> downloadPdf(@PathVariable UUID receiptId,
                                         @AuthenticationPrincipal Jwt jwt,
                                         Authentication auth) {
        Receipt receipt = receipts.findById(receiptId).orElse(null);
        if (receipt == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Receipt not found."));
        }
        if (!canAccess(receipt.getTenantId(), receipt.getUnitId(), jwt, auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
        }
        byte[] pdfBytes = receiptService.generatePdf(receipt);
        String filename = receiptService.buildAttachmentFilename(receipt);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentLength(pdfBytes.length)
                .body(pdfBytes);
    }

    @Operation(summary = "Share payment receipt as a PDF attachment via email")
    @PostMapping("/{receiptId}/email")
    public ResponseEntity<?> shareByEmail(@PathVariable UUID receiptId,
                                          @RequestBody(required = false) @Valid ShareReceiptEmailRequest req,
                                          @AuthenticationPrincipal Jwt jwt,
                                          Authentication auth) {
        Receipt receipt = receipts.findById(receiptId).orElse(null);
        if (receipt == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Receipt not found."));
        }
        if (!canAccess(receipt.getTenantId(), receipt.getUnitId(), jwt, auth)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
        }
        String targetEmail = (req != null && StringUtils.hasText(req.recipientEmail()))
                ? req.recipientEmail().trim()
                : receipt.getEmail();
        if (!StringUtils.hasText(targetEmail)) {
            return ResponseEntity.badRequest().body(Map.of("error", "No recipient email address is available."));
        }
        Receipt updated = receiptEmailNotification.sendAndRecord(receipt, targetEmail);
        return ResponseEntity.ok(ReceiptResponse.from(updated));
    }

    private boolean canAccess(UUID tenantId, UUID unitId, Jwt jwt, Authentication auth) {
        UUID userId = authority.userId(jwt);
        if (authority.isAdmin(auth) || tenantId.equals(userId)) {
            return true;
        }
        var unit = units.findById(unitId).orElse(null);
        return unit != null && authority.hasPropertyAccess(userId, authority.role(jwt), unit.getProperty());
    }

    public record ShareReceiptEmailRequest(@Email String recipientEmail) {
    }
}
