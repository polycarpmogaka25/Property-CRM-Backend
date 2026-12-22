package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.repo.PaymentAttempt;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
@Tag(name = "Payments", description = "T06, AD05 idempotent M-Pesa & direct reference payments")
public class PaymentController {

    private final PaymentAttemptRepository attempts;

    private final UnitRepository units;

    private final AuthorityService authority;

    private final AuditService audit;

    public record InitiatePaymentRequest(
            @NotNull UUID unitId,
            @NotNull UUID invoiceId,
            @NotBlank String purpose,
            @NotBlank String paymentMethod, // MPESA | BANK_TRANSFER | CHEQUE
            @Positive long amountMinor,
            @NotBlank String currency,
            String phoneNumber,
            String transactionReference
    ) {}

    public record VerifyDirectRequest(@NotBlank String decision, @NotBlank String reason) {}

    @Operation(summary = "Initiate M-Pesa STK Push (202) or submit direct payment reference for review (QA05)")
    @PreAuthorize("hasRole('TENANT')")
    @Transactional
    @PostMapping
    public ResponseEntity<?> initiate(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody InitiatePaymentRequest req,
            @AuthenticationPrincipal Jwt jwt) {

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Idempotency-Key header is required."));
        }

        UUID tenantId = authority.userId(jwt);
        String hash = hashPayload(tenantId, req);

        // Idempotent replay check (QA05)
        var existing = attempts.findByIdempotencyKey(idempotencyKey.trim());
        if (existing.isPresent()) {
            if (!existing.get().getRequestHash().equals(hash)) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Map.of("error", "Idempotency-Key already used with a different payload."));
            }
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(existing.get());
        }

        var unit = units.findById(req.unitId()).orElse(null);
        if (unit == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Unit not found."));

        String method = req.paymentMethod().trim().toUpperCase(Locale.ROOT);
        if ("MPESA".equals(method)) {
            if (req.transactionReference() != null && !req.transactionReference().isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Leave transactionReference blank for MPESA STK Push."));
            }
            String msisdn = normalizeMsisdn(req.phoneNumber());
            if (!msisdn.matches("^254[71]\\d{8}$")) {
                return ResponseEntity.badRequest().body(Map.of("error", "Valid Kenyan MSISDN (2547... or 2541...) required."));
            }
            // Persist attempt BEFORE calling Safaricom Daraja
            String checkoutId = "ws_CO_" + UUID.randomUUID().toString().replace("-", "").substring(0, 18);
            var saved = attempts.save(PaymentAttempt.builder()
                    .idempotencyKey(idempotencyKey.trim()).requestHash(hash)
                    .tenantId(tenantId).unitId(unit.getId()).propertyId(unit.getProperty().getId())
                    .invoiceId(req.invoiceId()).purpose(req.purpose().toUpperCase(Locale.ROOT))
                    .method("MPESA").amountMinor(req.amountMinor()).currency(req.currency().toUpperCase(Locale.ROOT))
                    .phoneMsisdn(msisdn).checkoutRequestId(checkoutId)
                    .status("PENDING").createdAt(Instant.now()).build());

            // Invoke your Daraja STK Push client here using checkoutId & saved.getAmountMinor()
            audit.record("PAYMENT_ATTEMPT", saved.getId(), "INITIATED", "PENDING", tenantId, authority.role(jwt), saved.getPropertyId(), "STK queued", saved.getVersion());
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(saved);
        }

        // Direct references require independent admin verification (AD05)
        if (req.transactionReference() == null || req.transactionReference().isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "transactionReference is required for direct payments."));
        }
        var saved = attempts.save(PaymentAttempt.builder()
                .idempotencyKey(idempotencyKey.trim()).requestHash(hash)
                .tenantId(tenantId).unitId(unit.getId()).propertyId(unit.getProperty().getId())
                .invoiceId(req.invoiceId()).purpose(req.purpose().toUpperCase(Locale.ROOT))
                .method(method).amountMinor(req.amountMinor()).currency(req.currency().toUpperCase(Locale.ROOT))
                .directReference(req.transactionReference().trim())
                .status("VERIFYING").createdAt(Instant.now()).build());

        audit.record("PAYMENT_ATTEMPT", saved.getId(), "INITIATED", "VERIFYING", tenantId, authority.role(jwt), saved.getPropertyId(), "Direct ref submitted", saved.getVersion());
        return ResponseEntity.status(HttpStatus.ACCEPTED).body(saved);
    }

    @Operation(summary = "List own payments (tenant) or scoped payments")
    @Transactional(readOnly = true)
    @GetMapping
    public ResponseEntity<List<PaymentAttempt>> list(@AuthenticationPrincipal Jwt jwt, Authentication auth) {
        UUID userId = authority.userId(jwt);
        return ResponseEntity.ok(authority.isAdmin(auth) ? attempts.findAll() : attempts.findByTenantIdOrderByCreatedAtDesc(userId));
    }

    @Operation(summary = "Get single payment attempt/receipt with strict ownership check (QA01)")
    @Transactional(readOnly = true)
    @GetMapping("/{paymentId}")
    public ResponseEntity<?> getOne(@PathVariable UUID paymentId, @AuthenticationPrincipal Jwt jwt, Authentication auth) {
        UUID userId = authority.userId(jwt);
        var a = attempts.findById(paymentId).orElse(null);
        if (a == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Payment not found."));
        var unit = units.findById(a.getUnitId()).orElse(null);
        boolean allowed = authority.isAdmin(auth) || a.getTenantId().equals(userId)
                || (unit != null && authority.hasPropertyAccess(userId, authority.role(jwt), unit.getProperty()));
        if (!allowed) return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
        return ResponseEntity.ok(a);
    }

    @Operation(summary = "Query STK Push status by CheckoutRequestID (owner or authorized reviewer)")
    @Transactional(readOnly = true)
    @GetMapping("/mpesa/query/{checkoutRequestId}")
    public ResponseEntity<?> queryMpesa(@PathVariable String checkoutRequestId, @AuthenticationPrincipal Jwt jwt, Authentication auth) {
        UUID userId = authority.userId(jwt);
        var a = attempts.findAll().stream()
                .filter(p -> checkoutRequestId.equals(p.getCheckoutRequestId()))
                .findFirst().orElse(null);
        if (a == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Attempt not found."));
        var unit = units.findById(a.getUnitId()).orElse(null);
        boolean allowed = authority.isAdmin(auth) || a.getTenantId().equals(userId)
                || (unit != null && authority.hasPropertyAccess(userId, authority.role(jwt), unit.getProperty()));
        if (!allowed) return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
        return ResponseEntity.ok(a);
    }

    @Operation(summary = "Independently verify or reject a direct payment reference (AD05)")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping("/{paymentId}/verify-direct")
    public ResponseEntity<?> verifyDirect(@PathVariable UUID paymentId, @Valid @RequestBody VerifyDirectRequest req, @AuthenticationPrincipal Jwt jwt) {
        UUID actorId = authority.userId(jwt);
        var a = attempts.findById(paymentId).orElse(null);
        if (a == null) return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Payment not found."));
        if (!"VERIFYING".equals(a.getStatus())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Payment is not awaiting verification (" + a.getStatus() + ")."));
        }
        var unit = units.findById(a.getUnitId()).orElseThrow();
        if (!authority.canApproveAmount(actorId, authority.role(jwt), unit.getProperty(), a.getAmountMinor(), a.getTenantId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Independent financial authority within limit required."));
        }

        String decision = req.decision().trim().toUpperCase(Locale.ROOT);
        if ("VERIFIED".equals(decision)) {
            a.setStatus("COMPLETED");
            a.setPaidAt(Instant.now());
            a.setVerifiedBy(actorId);
        } else if ("REJECTED".equals(decision)) {
            a.setStatus("FAILED");
            a.setVerifiedBy(actorId);
        } else {
            return ResponseEntity.badRequest().body(Map.of("error", "decision must be VERIFIED or REJECTED."));
        }
        attempts.save(a);
        audit.record("PAYMENT_ATTEMPT", a.getId(), "VERIFYING", a.getStatus(), actorId, authority.role(jwt), a.getPropertyId(), req.reason(), a.getVersion());
        return ResponseEntity.ok(a);
    }

    private String normalizeMsisdn(String raw) {
        return raw == null ? "" : raw.trim().replaceFirst("^\\+", "");
    }

    private String hashPayload(UUID tenantId, InitiatePaymentRequest r) {
        String raw = tenantId + "|" + r.unitId() + "|" + r.invoiceId() + "|" + r.purpose() + "|" + r.paymentMethod() + "|" + r.amountMinor() + "|" + r.currency() + "|" + Objects.toString(r.transactionReference(), "");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}

