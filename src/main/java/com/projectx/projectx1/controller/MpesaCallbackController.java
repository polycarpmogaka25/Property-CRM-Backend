package com.projectx.projectx1.controller;

import module java.base;
import com.projectx.projectx1.service.PaymentPostingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.JsonNode;

/**
 * Receives Safaricom M-Pesa STK Push webhooks and delegates verified results to payment posting.
 */
@Slf4j
@RestController
@RequestMapping("/mpesa")
@RequiredArgsConstructor
@Tag(name = "M-Pesa Webhooks", description = "Callback endpoints")
public class MpesaCallbackController {

    private final PaymentPostingService postingService;

    @Operation(summary = "STK Push Callback")
    @SecurityRequirements
    @PostMapping("/callback")
    public ResponseEntity<?> handleStkCallback(@RequestBody JsonNode body) {
        try {
            var stkCallback = body.path("Body").path("stkCallback");
            if (stkCallback.isMissingNode() || stkCallback.isNull()) {
                log.warn("M-Pesa callback missing Body.stkCallback");
                return ack();
            }

            var checkoutRequestId = stkCallback.path("CheckoutRequestID").asString("");
            var resultCode = stkCallback.path("ResultCode").asInt(-1);
            var resultDesc = stkCallback.path("ResultDesc").asString("");

            if (checkoutRequestId.isBlank()) {
                log.warn("M-Pesa callback missing CheckoutRequestID");
                return ack();
            }

            var receipt = extractItemString(stkCallback);
            var amountMinor = extractAmountMinor(stkCallback);
            var transactionTime = extractTransactionTime(stkCallback);

            if (transactionTime != null) {
                postingService.applyProviderResult(checkoutRequestId, resultCode, resultDesc, receipt, amountMinor, "CALLBACK", transactionTime);
            } else {
                postingService.applyProviderResult(checkoutRequestId, resultCode, resultDesc, receipt, amountMinor, "CALLBACK");
            }
        } catch (Exception e) {
            log.error("Error processing M-Pesa callback: {}", e.getMessage(), e);
        }
        // Always acknowledge HTTP 200 to prevent retry storms
        return ack();
    }

    private ResponseEntity<?> ack() {
        return ResponseEntity.ok(Map.of("ResultCode", 0, "ResultDesc", "Accepted"));
    }

    private String extractItemString(JsonNode stkCallback) {
        var items = stkCallback.path("CallbackMetadata").path("Item");
        if (!items.isArray()) return null;
        for (JsonNode item : items) {
            if ("MpesaReceiptNumber".equals(item.path("Name").asString(""))) {
                var val = item.path("Value");
                return (val.isMissingNode() || val.isNull()) ? null : val.asString();
            }
        }
        return null;
    }

    private Long extractAmountMinor(JsonNode stkCallback) {

        var items = stkCallback.path("CallbackMetadata").path("Item");

        if (!items.isArray())
            return null;
        for (JsonNode item : items) {
            
            if ("Amount".equals(item.path("Name").asString(""))) {

                var val = item.path("Value");

                if (val.isMissingNode() || val.isNull())
                    return null;
                var major = val.isNumber()
                        ? val.decimalValue()
                        : new BigDecimal(val.asString().trim());
                return major.movePointRight(2).longValueExact();
            }
        }
        return null;
    }

    private Instant extractTransactionTime(JsonNode stkCallback) {
        var items = stkCallback.path("CallbackMetadata").path("Item");
        if (!items.isArray()) {
            return null;
        }
        for (JsonNode item : items) {
            if ("TransactionDate".equals(item.path("Name").asString(""))) {
                var val = item.path("Value");
                if (val.isMissingNode() || val.isNull()) {
                    return null;
                }
                var raw = val.asString("").trim();
                if (raw.isEmpty()) {
                    return null;
                }
                try {
                    var formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
                    return LocalDateTime.parse(raw, formatter)
                            .atZone(ZoneId.of("Africa/Nairobi"))
                            .toInstant();
                } catch (DateTimeParseException ex) {
                    log.warn("Unable to parse M-Pesa TransactionDate '{}'", raw);
                    return null;
                }
            }
        }
        return null;
    }
}