package com.projectx.projectx1.controller;

import module java.base;
import com.projectx.projectx1.dto.PaymentMethod;
import com.projectx.projectx1.dto.PaymentStatus;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.entity.Payment;
import com.projectx.projectx1.dto.entity.Tenant;
import com.projectx.projectx1.dto.repo.PaymentRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.repo.UserRepository;
import com.projectx.projectx1.dto.request.CreatePaymentRequest;
import com.projectx.projectx1.dto.response.PaymentResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/payments")
@RequiredArgsConstructor
@Tag(name = "Payments", description = "Deposit & rent payments with M-Pesa STK Push and shared visibility")
public class PaymentController {

    private final PaymentRepository paymentRepository;
    private final UnitRepository unitRepository;
    private final UserRepository userRepository;
    private final com.projectx.projectx1.utils.Daraja daraja;

    @Operation(summary = "Pay deposit and rent (triggers M-Pesa STK Push when paymentMethod is MPESA)")
    @PreAuthorize("hasRole('TENANT')")
    @Transactional
    @PostMapping
    public ResponseEntity<?> payDepositAndRent(
            @Valid @RequestBody CreatePaymentRequest request,
            @AuthenticationPrincipal Jwt jwt) {

        var tenantId = UUID.fromString(jwt.getSubject());
        var unit = unitRepository.findById(request.unitId()).orElse(null);

        if (unit == null) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                    .body(Map.of("error", "Unit not found."));
        }

        if (unit.getStatus() != UnitStatus.RESERVED
                || unit.getReservedByTenant() == null
                || !unit.getReservedByTenant().getId().equals(tenantId)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "Unit is not reserved for your account."));
        }

        var tenant = (Tenant) userRepository.findById(tenantId)
                .orElseThrow(() -> new IllegalArgumentException("Tenant account not found."));

        BigDecimal totalAmount = request.depositAmount().add(request.rentAmount());

        // M-Pesa STK Push (Async — completed by MpesaCallbackController)
        if (request.paymentMethod() == PaymentMethod.MPESA) {
            if (request.phoneNumber() == null || request.phoneNumber().isBlank()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "phoneNumber is required for MPESA STK Push."));
            }

            var amountInt = totalAmount.setScale(0, RoundingMode.CEILING).intValueExact();
            String accountRef = "UNIT-" + unit.getUnitNumber();

            Map<String, Object> stkRes = daraja.push(request.phoneNumber().trim(), amountInt, accountRef);
            if (stkRes == null || !stkRes.containsKey("CheckoutRequestID")) {
                return ResponseEntity.status(HttpStatus.BAD_GATEWAY)
                        .body(Map.of("error", "Failed to initiate M-Pesa STK Push."));
            }

            String checkoutRequestId = String.valueOf(stkRes.get("CheckoutRequestID"));

            var payment = Payment.builder()
                    .unit(unit)
                    .tenant(tenant)
                    .depositPaid(request.depositAmount())
                    .rentPaid(request.rentAmount())
                    .totalAmount(totalAmount)
                    .paymentMethod(PaymentMethod.MPESA)
                    .status(PaymentStatus.PENDING)
                    .transactionReference(checkoutRequestId)
                    .build();

            var saved = paymentRepository.save(payment);
            return ResponseEntity.status(HttpStatus.ACCEPTED)
                    .body(Map.of(
                            "message", "STK Push sent. Enter your M-Pesa PIN to complete payment.",
                            "checkoutRequestId", checkoutRequestId,
                            "payment", PaymentResponse.from(saved)
                    ));
        }

        // Direct/Non-MPESA payment
        if (paymentRepository.existsByTransactionReferenceIgnoreCase(request.transactionReference())) {
            return ResponseEntity.badRequest()
                    .body(Map.of("error", "Duplicate transaction reference."));
        }

        var payment = Payment.builder()
                .unit(unit)
                .tenant(tenant)
                .depositPaid(request.depositAmount())
                .rentPaid(request.rentAmount())
                .totalAmount(totalAmount)
                .paymentMethod(request.paymentMethod())
                .status(PaymentStatus.COMPLETED)
                .transactionReference(request.transactionReference().trim())
                .paidAt(Instant.now())
                .build();

        unit.setStatus(UnitStatus.OCCUPIED);
        unit.setReservedUntil(null);
        unitRepository.save(unit);

        var saved = paymentRepository.save(payment);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(PaymentResponse.from(saved));
    }

    @Operation(summary = "Query M-Pesa STK Push status by CheckoutRequestID")
    @PreAuthorize("hasRole('TENANT')")
    @GetMapping("/mpesa/query/{checkoutRequestId}")
    public ResponseEntity<?> queryStkStatus(@PathVariable String checkoutRequestId) {
        return ResponseEntity.ok(daraja.query(checkoutRequestId));
    }

    @Operation(summary = "List payments visible to the authenticated user")
    @GetMapping
    public ResponseEntity<List<PaymentResponse>> listPayments(@AuthenticationPrincipal Jwt jwt, Authentication auth) {

        var userId = UUID.fromString(jwt.getSubject());
        boolean isAdmin = auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));

        List<Payment> payments = isAdmin
                ? paymentRepository.findAll()
                : paymentRepository.findAllVisibleToUser(userId);

        return ResponseEntity.ok(payments.stream().map(PaymentResponse::from).toList());
    }

    @Operation(summary = "Get a single payment receipt")
    @PreAuthorize("@propertyAccess.canViewPayment(authentication, #paymentId)")
    @GetMapping("/{paymentId}")
    public ResponseEntity<?> getPayment(@PathVariable UUID paymentId) {
        return paymentRepository.findById(paymentId)
                .map(p -> ResponseEntity.ok(PaymentResponse.from(p)))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }
}