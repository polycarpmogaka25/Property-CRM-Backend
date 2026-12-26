package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import com.projectx.projectx1.service.PaymentCompletedEvent;
import com.projectx.projectx1.utils.Daraja;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.*;

/**
 * Initiates idempotent M-Pesa STK Push and direct-reference payments for tenant units and queries status.
 */
@RestController
@RequestMapping("/api/payments")
@Tag(name = "Payments", description = "T06, AD05 idempotent M-Pesa & direct reference payments")
public class PaymentController {

    private final PaymentAttemptRepository attempts;

    private final UnitRepository units;

    private final AuthorityService authority;

    private final AuditService audit;

    private final Daraja daraja;

    private final TransactionTemplate transactions;

    private final ApplicationEventPublisher eventPublisher;

    public PaymentController(PaymentAttemptRepository attempts, UnitRepository units,
                             AuthorityService authority, AuditService audit, Daraja daraja,
                             PlatformTransactionManager transactionManager,
                             ApplicationEventPublisher eventPublisher) {
        this.attempts = attempts;
        this.units = units;
        this.authority = authority;
        this.audit = audit;
        this.daraja = daraja;
        this.transactions = new TransactionTemplate(transactionManager);
        this.eventPublisher = eventPublisher;
    }

    @Operation(summary = "Initiate M-Pesa STK Push (202) or submit direct payment reference for review")
    @PreAuthorize("hasRole('TENANT')")
    @PostMapping
    public ResponseEntity<?> initiate(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody InitiatePaymentRequest req,
            @AuthenticationPrincipal Jwt jwt) {

        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Idempotency-Key header is required."));
        }

        var tenantId = authority.userId(jwt);
        var hash = hashPayload(tenantId, req);

        // Idempotent replay check
        var existing = attempts.findByIdempotencyKey(idempotencyKey.trim());
        if (existing.isPresent()) {
            if (!existing.get().getRequestHash().equals(hash)) {
                return ResponseEntity.status(HttpStatus.CONFLICT)
                        .body(Map.of("error", "Idempotency-Key already used with a different payload."));
            }
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(existing.get());
        }

        var unit = units.findById(req.unitId()).orElse(null);
        if (unit == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Unit not found."));
        if (!Objects.equals(unit.getReservedByTenantId(), tenantId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Payments can only be initiated for your own reserved or occupied unit."));
        }

        var method = req.paymentMethod().trim().toUpperCase(Locale.ROOT);
        if ("MPESA".equals(method)) {
            if (req.transactionReference() != null && !req.transactionReference().isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Leave transactionReference blank for MPESA STK Push."));
            }
            if (!"KES".equalsIgnoreCase(req.currency()) || req.amountMinor() % 100 != 0
                    || req.amountMinor() / 100 > Integer.MAX_VALUE) {
                return ResponseEntity.badRequest().body(Map.of(
                        "error", "M-Pesa payments require a whole-shilling amount in KES."
                ));
            }
            var msisdn = normalizeMsisdn(req.phoneNumber());
            if (!msisdn.matches("^254[71]\\d{8}$")) {
                return ResponseEntity.badRequest().body(Map.of(
                        "error", "Valid Kenyan phone number required (07XXXXXXXX, 01XXXXXXXX, or 2547/2541 followed by 8 digits)."
                ));
            }
            // Persist attempt BEFORE calling Safaricom Daraja
            var saved = transactions.execute(status -> attempts.saveAndFlush(PaymentAttempt.builder()
                    .idempotencyKey(idempotencyKey.trim()).requestHash(hash)
                    .tenantId(tenantId)
                    .unitId(unit.getId())
                    .propertyId(unit.getProperty().getId())
                    .invoiceId(req.invoiceId())
                    .purpose(req.purpose().toUpperCase(Locale.ROOT))
                    .method("MPESA")
                    .amountMinor(req.amountMinor()).currency(req.currency().toUpperCase(Locale.ROOT))
                    .phoneMsisdn(msisdn)
                    .status("INITIATED")
                    .createdAt(Instant.now()).build()));

            Map<String, Object> providerResponse;
            try {
                providerResponse = daraja.push(
                        msisdn,
                        Math.toIntExact(saved.getAmountMinor() / 100),
                        "PAY" + saved.getId().toString().replace("-", "").substring(0, 9));
            } catch (HttpClientErrorException exception) {
                var description = "Daraja rejected the STK Push request.";
                saved = transitionAttempt(saved, "FAILED", description, null, tenantId, authority.role(jwt));
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Map.of("error", description, "payment", saved));
            } catch (ResourceAccessException exception) {
                saved = transitionAttempt(saved, "PENDING", "Daraja response timed out; reconciliation is pending.", null,
                        tenantId, authority.role(jwt));
                return ResponseEntity.status(HttpStatus.ACCEPTED).body(saved);
            }
            var responseCode = providerResponse == null
                    ? null
                    : Objects.toString(providerResponse.get("ResponseCode"), null);
            if (responseCode != null && !"0".equals(responseCode)) {
                var description = "Daraja rejected the STK Push request.";
                saved = transitionAttempt(saved, "FAILED", description, null, tenantId, authority.role(jwt));
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Map.of("error", description, "payment", saved));
            }
            var checkoutRequestId = providerResponse == null
                    ? null
                    : providerResponse.get("CheckoutRequestID");
            if (!(checkoutRequestId instanceof String checkoutId) || checkoutId.isBlank()) {
                saved = transitionAttempt(saved, "PENDING", "Daraja response did not include a CheckoutRequestID; reconciliation is pending.",
                        null, tenantId, authority.role(jwt));
                return ResponseEntity.status(HttpStatus.ACCEPTED).body(saved);
            }
            saved = transitionAttempt(saved, "PENDING",
                    Objects.toString(providerResponse.get("ResponseDescription"), "STK queued"), checkoutId,
                    tenantId, authority.role(jwt));
            return ResponseEntity.status(HttpStatus.ACCEPTED).body(saved);
        }

        // Direct references require independent admin verification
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
        var userId = authority.userId(jwt);
        return ResponseEntity.ok(authority.isAdmin(auth) ?
                attempts.findAll() :
                attempts.findByTenantIdOrderByCreatedAtDesc(userId));
    }

    @Operation(summary = "Get single payment attempt/receipt with strict ownership check ")
    @Transactional(readOnly = true)
    @GetMapping("/{paymentId}")
    public ResponseEntity<?> getOne(@PathVariable UUID paymentId, @AuthenticationPrincipal Jwt jwt, Authentication auth) {
        var userId = authority.userId(jwt);
        var a = attempts.findById(paymentId).orElse(null);
        if (a == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Payment not found."));
        var unit = units.findById(a.getUnitId()).orElse(null);
        boolean allowed = authority.isAdmin(auth) || a.getTenantId().equals(userId)
                || (unit != null && authority.hasPropertyAccess(userId, authority.role(jwt), unit.getProperty()));
        if (!allowed)
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
        return ResponseEntity.ok(a);
    }

    @Operation(summary = "Query STK Push status by CheckoutRequestID (owner or authorized reviewer)")
    @Transactional(readOnly = true)
    @GetMapping("/mpesa/query/{checkoutRequestId}")
    public ResponseEntity<?> queryMpesa(@PathVariable String checkoutRequestId, @AuthenticationPrincipal Jwt jwt, Authentication auth) {
        var userId = authority.userId(jwt);
        var a = attempts.findAll().stream()
                .filter(p -> checkoutRequestId.equals(p.getCheckoutRequestId()))
                .findFirst().orElse(null);
        if (a == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Attempt not found."));
        var unit = units.findById(a.getUnitId()).orElse(null);
        boolean allowed = authority.isAdmin(auth) || a.getTenantId().equals(userId)
                || (unit != null && authority.hasPropertyAccess(userId, authority.role(jwt), unit.getProperty()));
        if (!allowed)
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Access denied."));
        var providerResponse = daraja.query(checkoutRequestId);
        if (providerResponse == null) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                    .body(Map.of("error", "Daraja returned an empty status response."));
        }
        return ResponseEntity.ok(providerResponse);
    }

    @Operation(summary = "Independently verify or reject a direct payment reference (AD05)")
    @PreAuthorize("hasAnyRole('ADMIN', 'LANDLORD')")
    @Transactional
    @PostMapping("/{paymentId}/verify-direct")
    public ResponseEntity<?> verifyDirect(@PathVariable UUID paymentId, @Valid @RequestBody VerifyDirectRequest req, @AuthenticationPrincipal Jwt jwt) {
        var actorId = authority.userId(jwt);
        var a = attempts.findById(paymentId).orElse(null);
        if (a == null)
            return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "Payment not found."));
        if (!"VERIFYING".equals(a.getStatus())) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", "Payment is not awaiting verification (" + a.getStatus() + ")."));
        }
        var unit = units.findById(a.getUnitId()).orElseThrow();
        if (!authority.canApproveAmount(actorId, authority.role(jwt), unit.getProperty(), a.getAmountMinor(), a.getTenantId())) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).body(Map.of("error", "Independent financial authority within limit required."));
        }

        var decision = req.decision().trim().toUpperCase(Locale.ROOT);
        Instant completedAt = null;

        if ("VERIFIED".equals(decision)) {
            completedAt = Instant.now();
            a.setStatus("COMPLETED");
            a.setTransactionTime(completedAt);
            a.setPaidAt(completedAt);
            a.setVerifiedBy(actorId);
        } else if ("REJECTED".equals(decision)) {
            a.setStatus("FAILED");
            a.setVerifiedBy(actorId);
        } else {
            return ResponseEntity.badRequest().body(Map.of("error", "decision must be VERIFIED or REJECTED."));
        }
        attempts.save(a);
        audit.record("PAYMENT_ATTEMPT", a.getId(), "VERIFYING", a.getStatus(), actorId, authority.role(jwt), a.getPropertyId(), req.reason(), a.getVersion());
        if (completedAt != null) {
            eventPublisher.publishEvent(new PaymentCompletedEvent(a.getId(), completedAt));
        }
        return ResponseEntity.ok(a);
    }

    private String normalizeMsisdn(String raw) {
        if (raw == null)
            return "";

        var cleaned = raw.trim()
                .replaceAll("[\\s-]+", "")
                .replaceFirst("^\\+(?=254)", "");

        if (cleaned.matches("^0[71]\\d{8}$")) {
            return "254" + cleaned.substring(1);
        }
        return cleaned;
    }

    private PaymentAttempt transitionAttempt(PaymentAttempt attempt, String status, String description,
                                             String checkoutRequestId, UUID actorId, UserRole actorRole) {
        return transactions.execute(transactionStatus -> {
            var managed = attempts.findById(attempt.getId()).orElseThrow();
            var prior = managed.getStatus();
            managed.setStatus(status);
            managed.setProviderDesc(description);
            if (checkoutRequestId != null) managed.setCheckoutRequestId(checkoutRequestId);
            var saved = attempts.save(managed);
            audit.record("PAYMENT_ATTEMPT", saved.getId(), prior, status, actorId, actorRole,
                    saved.getPropertyId(), description, saved.getVersion());
            return saved;
        });
    }

    private String hashPayload(UUID tenantId, InitiatePaymentRequest r) {
        var raw = tenantId + "|" + r.unitId() + "|" + r.invoiceId() + "|" + r.purpose() + "|" + r.paymentMethod() + "|" + r.amountMinor() + "|" + r.currency() + "|" + Objects.toString(r.phoneNumber(), "") + "|" + Objects.toString(r.transactionReference(), "");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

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
}

