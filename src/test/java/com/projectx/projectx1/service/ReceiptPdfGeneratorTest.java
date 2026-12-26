package com.projectx.projectx1.service;

import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfReader;
import com.itextpdf.kernel.pdf.canvas.parser.PdfTextExtractor;
import com.projectx.projectx1.dto.entity.entity.Receipt;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.Instant;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ReceiptPdfGeneratorTest {

    private final ReceiptPdfGenerator generator = new ReceiptPdfGenerator();

    @Test
    void generatesReadableItextPdfWithUniqueTransactionDetails() throws Exception {
        UUID paymentId = UUID.randomUUID();
        UUID invoiceId = UUID.randomUUID();
        Receipt receipt = Receipt.builder()
                .id(UUID.randomUUID())
                .receiptNumber("RCT-20261226-ABCD1234")
                .paymentAttemptId(paymentId)
                .invoiceId(invoiceId)
                .idempotencyKey("idem-key-001")
                .fullName("Jane (Doe) O'Connor")
                .email("jane.doe@example.com")
                .phoneMsisdn("254712345678")
                .mpesaReceiptNumber("UBC123XYZ4")
                .checkoutRequestId("ws_CO_26122026171530")
                .paymentMethod("MPESA")
                .purpose("MONTHLY_RENT")
                .amountMinor(1_250_050L)
                .currency("KES")
                .propertyName("Kilimani Heights")
                .propertyCode("PROP-001")
                .propertyLocation("Nairobi, Kenya")
                .unitNumber("B-12")
                .providerDescription("The service request is processed successfully.")
                .transactionTime(Instant.parse("2026-12-26T14:15:30Z"))
                .issuedAt(Instant.parse("2026-12-26T14:15:32Z"))
                .build();

        byte[] pdf = generator.generate(receipt);

        assertTrue(pdf.length > 0);
        try (PdfDocument parsed = new PdfDocument(new PdfReader(new ByteArrayInputStream(pdf)))) {
            assertEquals(1, parsed.getNumberOfPages());
            String text = PdfTextExtractor.getTextFromPage(parsed.getFirstPage());

            assertTrue(text.contains("PAYMENT RECEIPT"));
            assertTrue(text.contains("RCT-20261226-ABCD1234"));
            assertTrue(text.contains("Jane (Doe) O'Connor"));
            assertTrue(text.contains("jane.doe@example.com"));
            assertTrue(text.contains("254712345678"));
            assertTrue(text.contains("UBC123XYZ4"));
            assertTrue(text.contains("KES 12,500.50"));
            assertTrue(text.contains("2026-12-26 17:15:30 EAT"));
            assertTrue(text.contains("2026-12-26 14:15:30 UTC"));
            assertTrue(text.contains("ws_CO_26122026171530"));
            assertTrue(text.contains(paymentId.toString()));
            assertTrue(text.contains(invoiceId.toString()));
            assertTrue(text.contains("idem-key-001"));
            assertTrue(text.contains("Kilimani Heights (PROP-001)"));
            assertTrue(text.contains("B-12"));
        }
    }
}
