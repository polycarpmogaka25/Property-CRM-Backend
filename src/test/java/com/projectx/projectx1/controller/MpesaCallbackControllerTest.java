package com.projectx.projectx1.controller;

import com.projectx.projectx1.service.PaymentPostingService;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * Unit tests for M-Pesa STK callback handling in {@link MpesaCallbackController}.
 */
class MpesaCallbackControllerTest {

    @Test
    void successfulCallbackPostsReceiptAndAmount() throws Exception {
        PaymentPostingService posting = mock(PaymentPostingService.class);
        MpesaCallbackController controller = new MpesaCallbackController(posting);
        var body = JsonMapper.builder().build().readTree("""
                {
                  "Body": {
                    "stkCallback": {
                      "CheckoutRequestID": "checkout-123",
                      "ResultCode": 0,
                      "ResultDesc": "The service request is processed successfully.",
                      "CallbackMetadata": {
                        "Item": [
                          {"Name":"Amount","Value":125.50},
                          {"Name":"MpesaReceiptNumber","Value":"REC123"}
                        ]
                      }
                    }
                  }
                }
                """);

        var response = controller.handleStkCallback(body);

        assertEquals(200, response.getStatusCode().value());
        verify(posting).applyProviderResult(
                "checkout-123", 0,
                "The service request is processed successfully.",
                "REC123", 12_550L, "CALLBACK");
    }

    @Test
    void missingCheckoutAlwaysAcknowledges() throws Exception {
        PaymentPostingService posting = mock(PaymentPostingService.class);
        MpesaCallbackController controller = new MpesaCallbackController(posting);
        var body = JsonMapper.builder().build().readTree("""
                {"Body":{"stkCallback":{"ResultCode":1,"ResultDesc":"Cancelled"}}}
                """);

        var response = controller.handleStkCallback(body);

        assertEquals(200, response.getStatusCode().value());
        verifyNoInteractions(posting);
    }

    @Test
    void malformedCallbackAlwaysAcknowledges() throws Exception {
        PaymentPostingService posting = mock(PaymentPostingService.class);
        MpesaCallbackController controller = new MpesaCallbackController(posting);

        var response = controller.handleStkCallback(
                JsonMapper.builder().build().readTree("{}"));

        assertEquals(200, response.getStatusCode().value());
        verifyNoInteractions(posting);
    }

    @Test
    void callbackWithTransactionDatePassesParsedInstant() throws Exception {
        PaymentPostingService posting = mock(PaymentPostingService.class);
        MpesaCallbackController controller = new MpesaCallbackController(posting);
        var body = JsonMapper.builder().build().readTree("""
                {
                  "Body": {
                    "stkCallback": {
                      "CheckoutRequestID": "checkout-456",
                      "ResultCode": 0,
                      "ResultDesc": "Success",
                      "CallbackMetadata": {
                        "Item": [
                          {"Name":"Amount","Value":15000},
                          {"Name":"MpesaReceiptNumber","Value":"UBC123XYZ4"},
                          {"Name":"TransactionDate","Value":20261226171530}
                        ]
                      }
                    }
                  }
                }
                """);

        Instant expectedTime = LocalDateTime.parse("20261226171530", DateTimeFormatter.ofPattern("yyyyMMddHHmmss"))
                .atZone(ZoneId.of("Africa/Nairobi"))
                .toInstant();

        var response = controller.handleStkCallback(body);

        assertEquals(200, response.getStatusCode().value());
        verify(posting).applyProviderResult(
                "checkout-456", 0, "Success", "UBC123XYZ4", 1_500_000L, "CALLBACK", expectedTime);
    }
}
