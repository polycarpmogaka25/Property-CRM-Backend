package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.entity.entity.Receipt;
import jakarta.mail.Multipart;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Instant;
import java.util.Properties;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReceiptEmailNotificationTest {

    private Receipt sampleReceipt() {
        return Receipt.builder()
                .id(UUID.randomUUID())
                .receiptNumber("RCT-20261226-XYZ12345")
                .paymentAttemptId(UUID.randomUUID())
                .invoiceId(UUID.randomUUID())
                .idempotencyKey("idem-99")
                .fullName("John Kamau")
                .email("john.kamau@example.com")
                .phoneMsisdn("254700111222")
                .mpesaReceiptNumber("UBC777KLM9")
                .checkoutRequestId("ws_CO_999")
                .paymentMethod("MPESA")
                .purpose("MONTHLY_RENT")
                .amountMinor(1_500_000L)
                .currency("KES")
                .propertyName("Riverside Court")
                .propertyCode("RC-02")
                .unitNumber("C-03")
                .transactionTime(Instant.parse("2026-12-26T14:15:30Z"))
                .issuedAt(Instant.parse("2026-12-26T14:15:31Z"))
                .build();
    }

    @Test
    void attachesReceiptPdfAndIncludesUniqueTransactionDetails() throws Exception {
        var sender = mock(JavaMailSender.class);
        var mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(sender.createMimeMessage()).thenReturn(mimeMessage);

        @SuppressWarnings("unchecked")
        var senders = (ObjectProvider<JavaMailSender>) mock(ObjectProvider.class);
        when(senders.getIfAvailable()).thenReturn(sender);

        var receiptService = mock(ReceiptService.class);
        var receipt = sampleReceipt();
        byte[] pdfBytes = new ReceiptPdfGenerator().generate(receipt);
        when(receiptService.buildAttachmentFilename(receipt)).thenReturn("receipt-RCT-20261226-XYZ12345.pdf");

        var notification = new ReceiptEmailNotification(senders, receiptService, "billing@example.com", "smtp.example.com", "Project X");

        String status = notification.sendReceiptEmail(receipt, pdfBytes, receipt.getEmail());

        assertEquals("SENT", status);
        verify(sender).send(mimeMessage);
        assertEquals("Payment Receipt - RCT-20261226-XYZ12345", mimeMessage.getSubject());
        assertEquals("john.kamau@example.com", mimeMessage.getAllRecipients()[0].toString());

        mimeMessage.saveChanges();
        Multipart mixed = (Multipart) mimeMessage.getContent();
        assertEquals(2, mixed.getCount());

        MimeBodyPart attachment = (MimeBodyPart) mixed.getBodyPart(1);
        assertEquals("receipt-RCT-20261226-XYZ12345.pdf", attachment.getFileName());
        assertTrue(attachment.getContentType().toLowerCase().contains("application/pdf"));
    }

    @Test
    void skipsWhenSmtpNotConfigured() {
        @SuppressWarnings("unchecked")
        var senders = (ObjectProvider<JavaMailSender>) mock(ObjectProvider.class);
        var receiptService = mock(ReceiptService.class);
        var notification = new ReceiptEmailNotification(senders, receiptService, "billing@example.com", "", "Project X");

        String status = notification.sendReceiptEmail(sampleReceipt(), new byte[]{1, 2, 3}, "john@example.com");

        assertEquals("SKIPPED", status);
        verifyNoInteractions(senders);
    }

    @Test
    void onPaymentCompletedIssuesReceiptAndTriggersEmail() {
        @SuppressWarnings("unchecked")
        var senders = (ObjectProvider<JavaMailSender>) mock(ObjectProvider.class);
        var receiptService = mock(ReceiptService.class);
        var receipt = sampleReceipt();
        byte[] pdfBytes = new byte[]{37, 80, 68, 70};
        Instant txTime = receipt.getTransactionTime();

        when(receiptService.issueReceiptForPayment(receipt.getPaymentAttemptId(), txTime)).thenReturn(receipt);
        when(receiptService.generatePdf(receipt)).thenReturn(pdfBytes);
        when(receiptService.recordEmailStatus(eq(receipt.getId()), eq("SKIPPED"), eq(receipt.getEmail()), isNull()))
                .thenReturn(receipt);

        var notification = new ReceiptEmailNotification(senders, receiptService, "billing@example.com", "", "Project X");
        notification.onPaymentCompleted(new PaymentCompletedEvent(receipt.getPaymentAttemptId(), txTime));

        verify(receiptService).issueReceiptForPayment(receipt.getPaymentAttemptId(), txTime);
        verify(receiptService).recordEmailStatus(receipt.getId(), "SKIPPED", receipt.getEmail(), null);
    }
}
