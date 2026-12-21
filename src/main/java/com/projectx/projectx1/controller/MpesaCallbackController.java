package com.projectx.projectx1.controller;

import module java.base;
import com.projectx.projectx1.dto.PaymentStatus;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.repo.PaymentRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@RestController
@RequestMapping("/mpesa")
@RequiredArgsConstructor
@Tag(name = "M-Pesa Webhooks", description = "Safaricom Daraja callback endpoints")
public class MpesaCallbackController {

    private final PaymentRepository paymentRepository;

    private final UnitRepository unitRepository;

    private final ObjectMapper objectMapper;

    @Operation(summary = "Safaricom Daraja STK Push Callback")
    @SecurityRequirements
    @Transactional
    @PostMapping("/callback")
    @SuppressWarnings("unchecked")
    public ResponseEntity<?> handleStkCallback(@RequestBody Map<String, Object> body) {
        try {
            var bodyMap = (Map<String, Object>) body.get("Body");
            if (bodyMap == null) {
                log.warn("Received M-Pesa callback with missing Body");
                return ResponseEntity.ok(Map.of("ResultCode", 0, "ResultDesc", "Accepted"));
            }

            var stkCallback = (Map<String, Object>) bodyMap.get("stkCallback");
            if (stkCallback == null) {
                log.warn("Received M-Pesa callback with missing stkCallback");
                return ResponseEntity.ok(Map.of("ResultCode", 0, "ResultDesc", "Accepted"));
            }

            String checkoutRequestId = String.valueOf(stkCallback.get("CheckoutRequestID"));
            int resultCode = ((Number) stkCallback.get("ResultCode")).intValue();
            String resultDesc = String.valueOf(stkCallback.get("ResultDesc"));

            var paymentOpt = paymentRepository.findByTransactionReference(checkoutRequestId);
            if (paymentOpt.isEmpty()) {
                log.warn("Received M-Pesa callback for unknown CheckoutRequestID: {}", checkoutRequestId);
                return ResponseEntity.ok(Map.of("ResultCode", 0, "ResultDesc", "Accepted"));
            }

            var payment = paymentOpt.get();

            // Idempotency guard: ignore duplicate callbacks for already completed payments
            if (payment.getStatus() == PaymentStatus.COMPLETED) {
                log.info("Ignoring duplicate M-Pesa callback for already COMPLETED payment. CheckoutRequestID={}",
                        checkoutRequestId);
                return ResponseEntity.ok(Map.of("ResultCode", 0, "ResultDesc", "Accepted"));
            }

            if (resultCode == 0) {
                var stkCallbackx = objectMapper.valueToTree(bodyMap.get("stkCallback"));
                String receiptNumber = extractMetadataValue(stkCallbackx);
                payment.setStatus(PaymentStatus.COMPLETED);
                payment.setPaidAt(Instant.now());
                if (receiptNumber != null) {
                    payment.setTransactionReference(receiptNumber);
                }

                // Transition Unit from RESERVED -> OCCUPIED
                var unit = payment.getUnit();
                unit.setStatus(UnitStatus.OCCUPIED);
                unit.setReservedUntil(null);
                unitRepository.save(unit);

                log.info("M-Pesa payment COMPLETED. Unit={} Receipt={}", unit.getId(), receiptNumber);
            } else {
                payment.setStatus(PaymentStatus.FAILED);
                log.warn("M-Pesa payment FAILED. CheckoutRequestID={} Code={} Desc={}",
                        checkoutRequestId, resultCode, resultDesc);
            }

            paymentRepository.save(payment);
        } catch (Exception e) {
            log.error("Error processing M-Pesa STK callback: {}", e.getMessage(), e);
        }

        // Always return HTTP 200 to Safaricom so it does not keep retrying
        return ResponseEntity.ok(Map.of("ResultCode", 0, "ResultDesc", "Accepted"));
    }

    private String extractMetadataValue(JsonNode stkCallback) {
        JsonNode items = stkCallback.path("CallbackMetadata").path("Item");
        if (!items.isArray()) {
            return null;
        }

        for (JsonNode item : items) {
            if ("MpesaReceiptNumber".equals(item.path("Name").asString())) {
                JsonNode value = item.path("Value");
                return value.isMissingNode() || value.isNull() ? null : value.asString();
            }
        }
        return null;
    }
}