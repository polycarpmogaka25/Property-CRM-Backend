package com.projectx.projectx1.controller;

import module java.base;
import com.projectx.projectx1.service.PaymentPostingService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

@Slf4j
@RestController
@RequestMapping("/mpesa")
@RequiredArgsConstructor
@Tag(name = "M-Pesa Webhooks", description = "Safaricom Daraja callback endpoints")
public class MpesaCallbackController {

    private final PaymentPostingService postingService;

    @Operation(summary = "Safaricom Daraja STK Push Callback")
    @SecurityRequirements
    @PostMapping("/callback")
    public ResponseEntity handleStkCallback(@RequestBody JsonNode body) {
        try {
            JsonNode stkCallback = body.path("Body").path("stkCallback");
            if (stkCallback.isMissingNode() || stkCallback.isNull()) {
                log.warn("M-Pesa callback missing Body.stkCallback");
                return ack();
            }

            String checkoutRequestId = stkCallback.path("CheckoutRequestID").asString("");
            int resultCode = stkCallback.path("ResultCode").asInt(-1);
            String resultDesc = stkCallback.path("ResultDesc").asString("");

            if (checkoutRequestId.isBlank()) {
                log.warn("M-Pesa callback missing CheckoutRequestID");
                return ack();
            }

            String receipt = extractItemString(stkCallback, "MpesaReceiptNumber");
            Long amountMinor = extractAmountMinor(stkCallback);

            postingService.applyProviderResult(
                    checkoutRequestId, resultCode, resultDesc, receipt, amountMinor, "CALLBACK");
        } catch (Exception e) {
            log.error("Error processing M-Pesa callback: {}", e.getMessage(), e);
        }
        // Always acknowledge HTTP 200 to prevent Safaricom retry storms
        return ack();
    }

    private ResponseEntity ack() {
        return ResponseEntity.ok(Map.of("ResultCode", 0, "ResultDesc", "Accepted"));
    }

    private String extractItemString(JsonNode stkCallback, String name) {
        JsonNode items = stkCallback.path("CallbackMetadata").path("Item");
        if (!items.isArray()) return null;
        for (JsonNode item : items) {
            if (name.equals(item.path("Name").asString(""))) {
                JsonNode val = item.path("Value");
                return (val.isMissingNode() || val.isNull()) ? null : val.asString();
            }
        }
        return null;
    }

    private Long extractAmountMinor(JsonNode stkCallback) {
        JsonNode items = stkCallback.path("CallbackMetadata").path("Item");
        if (!items.isArray()) return null;
        for (JsonNode item : items) {
            if ("Amount".equals(item.path("Name").asString(""))) {
                JsonNode val = item.path("Value");
                if (val.isMissingNode() || val.isNull()) return null;
                BigDecimal major = val.isNumber()
                        ? val.decimalValue()
                        : new BigDecimal(val.asString().trim());
                return major.movePointRight(2).longValueExact();
            }
        }
        return null;
    }
}