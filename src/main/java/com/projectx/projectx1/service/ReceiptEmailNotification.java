package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.entity.entity.Receipt;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.mail.MailAuthenticationException;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.StringUtils;
import org.springframework.web.util.HtmlUtils;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.Year;

/**
 * Generates and emails official PDF payment receipts as attachments once payments commit successfully.
 */
@Slf4j
@Component
public class ReceiptEmailNotification {

    private final ObjectProvider<JavaMailSender> mailSenders;
    private final ReceiptService receiptService;
    private final String fromAddress;
    private final String mailHost;
    private final String senderName;

    public ReceiptEmailNotification(
            ObjectProvider<JavaMailSender> mailSenders,
            ReceiptService receiptService,
            @Value("${spring.mail.username:}") String fromAddress,
            @Value("${spring.mail.host:}") String mailHost,
            @Value("${app.notifications.email.sender-name:Project X}") String senderName) {
        this.mailSenders = mailSenders;
        this.receiptService = receiptService;
        this.fromAddress = fromAddress;
        this.mailHost = mailHost;
        this.senderName = senderName;
    }

    @Async
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onPaymentCompleted(PaymentCompletedEvent event) {
        if (event == null || event.paymentAttemptId() == null) {
            log.warn("Receipt notification skipped. PaymentAttempt ID is missing.");
            return;
        }
        try {
            Receipt receipt = receiptService.issueReceiptForPayment(event.paymentAttemptId(), event.transactionTime());
            sendAndRecord(receipt, receipt.getEmail());
        } catch (Exception ex) {
            log.error("Failed to issue or send receipt for payment {}. Error: {}",
                    event.paymentAttemptId(), ex.getMessage(), ex);
        }
    }

    public Receipt sendAndRecord(Receipt receipt, String recipientEmail) {
        byte[] pdfBytes = receiptService.generatePdf(receipt);
        String target = StringUtils.hasText(recipientEmail) ? recipientEmail.trim() : null;
        String status = sendReceiptEmail(receipt, pdfBytes, target);
        Instant emailedAt = "SENT".equals(status) ? Instant.now() : null;
        return receiptService.recordEmailStatus(receipt.getId(), status, target, emailedAt);
    }

    public String sendReceiptEmail(Receipt receipt, byte[] pdfBytes, String recipientEmail) {
        if (!StringUtils.hasText(mailHost)) {
            log.warn("Receipt email skipped for {}. SMTP host is missing.", receipt.getReceiptNumber());
            return "SKIPPED";
        }
        if (!StringUtils.hasText(fromAddress)) {
            log.warn("Receipt email skipped for {}. Sender email is missing.", receipt.getReceiptNumber());
            return "SKIPPED";
        }
        if (!StringUtils.hasText(recipientEmail)) {
            log.warn("Receipt email skipped for {}. Recipient email is missing.", receipt.getReceiptNumber());
            return "SKIPPED";
        }
        JavaMailSender sender = mailSenders.getIfAvailable();
        if (sender == null) {
            log.warn("Receipt email skipped for {}. JavaMailSender unavailable.", receipt.getReceiptNumber());
            return "SKIPPED";
        }

        try {
            MimeMessage message = sender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(
                    message,
                    true,
                    StandardCharsets.UTF_8.name()
            );

            helper.setFrom(new InternetAddress(
                    fromAddress.trim(),
                    senderName,
                    StandardCharsets.UTF_8.name()
            ));
            helper.setValidateAddresses(true);
            helper.setTo(recipientEmail.trim());
            helper.setSubject("Payment Receipt - " + receipt.getReceiptNumber());

            String plainText = buildPlainText(receipt);
            String htmlContent = buildHtmlContent(receipt);
            helper.setText(plainText, htmlContent);

            String filename = receiptService.buildAttachmentFilename(receipt);
            helper.addAttachment(filename, new ByteArrayResource(pdfBytes), MediaType.APPLICATION_PDF_VALUE);

            sender.send(message);
            log.info("Receipt email {} with PDF attachment accepted by SMTP server.", receipt.getReceiptNumber());
            return "SENT";
        } catch (MailAuthenticationException ex) {
            log.error("SMTP authentication failed while sending receipt {}.", receipt.getReceiptNumber());
            return "FAILED";
        } catch (MailException ex) {
            log.error("Receipt email delivery failed for {}. Error type: {}",
                    receipt.getReceiptNumber(), ex.getClass().getSimpleName());
            return "FAILED";
        } catch (Exception ex) {
            log.error("Unable to prepare receipt email for {}. Error type: {}",
                    receipt.getReceiptNumber(), ex.getClass().getSimpleName());
            return "FAILED";
        }
    }

    private String buildPlainText(Receipt r) {
        String amount = ReceiptPdfGenerator.formatAmount(r.getAmountMinor(), r.getCurrency());
        String txRefLabel = StringUtils.hasText(r.getMpesaReceiptNumber())
                ? "M-Pesa Receipt Number"
                : "Transaction Reference";
        String txRef = StringUtils.hasText(r.getMpesaReceiptNumber())
                ? r.getMpesaReceiptNumber()
                : safeOrNA(r.getDirectReference());

        return """
                Hello %s,

                Thank you! Your payment has been confirmed and your official PDF receipt is attached to this email.

                Receipt Number: %s
                %s: %s
                Amount Paid: %s
                Payment Method: %s
                Purpose: %s
                Transaction Time (EAT): %s
                Transaction Time (UTC): %s
                Property: %s
                Unit: %s
                Phone Number: %s
                Payment Attempt ID: %s
                Invoice ID: %s

                Please keep the attached PDF receipt for your records.

                Kind regards,
                Project X Team

                (c) %d Project X. All rights reserved.
                """.formatted(
                safeOrNA(r.getFullName()),
                safeOrNA(r.getReceiptNumber()),
                txRefLabel,
                txRef,
                amount,
                formatEnum(r.getPaymentMethod()),
                formatEnum(r.getPurpose()),
                ReceiptPdfGenerator.formatTimestampEat(r.getTransactionTime()),
                ReceiptPdfGenerator.formatTimestampUtc(r.getTransactionTime()),
                buildPropertyDisplay(r),
                safeOrNA(r.getUnitNumber()),
                safeOrNA(r.getPhoneMsisdn()),
                r.getPaymentAttemptId(),
                r.getInvoiceId(),
                Year.now().getValue()
        );
    }

    private String buildHtmlContent(Receipt r) {
        String safeName = HtmlUtils.htmlEscape(safeOrNA(r.getFullName()));
        String safeReceiptNo = HtmlUtils.htmlEscape(safeOrNA(r.getReceiptNumber()));
        String txRefLabel = StringUtils.hasText(r.getMpesaReceiptNumber())
                ? "M-Pesa Receipt Number"
                : "Transaction Reference";
        String safeTxRef = HtmlUtils.htmlEscape(
                StringUtils.hasText(r.getMpesaReceiptNumber())
                        ? r.getMpesaReceiptNumber()
                        : safeOrNA(r.getDirectReference())
        );
        String safeAmount = HtmlUtils.htmlEscape(ReceiptPdfGenerator.formatAmount(r.getAmountMinor(), r.getCurrency()));
        String safeMethod = HtmlUtils.htmlEscape(formatEnum(r.getPaymentMethod()));
        String safePurpose = HtmlUtils.htmlEscape(formatEnum(r.getPurpose()));
        String safeTxTimeEat = HtmlUtils.htmlEscape(ReceiptPdfGenerator.formatTimestampEat(r.getTransactionTime()));
        String safeTxTimeUtc = HtmlUtils.htmlEscape(ReceiptPdfGenerator.formatTimestampUtc(r.getTransactionTime()));
        String safeProperty = HtmlUtils.htmlEscape(buildPropertyDisplay(r));
        String safeUnit = HtmlUtils.htmlEscape(safeOrNA(r.getUnitNumber()));
        String safePhone = HtmlUtils.htmlEscape(safeOrNA(r.getPhoneMsisdn()));
        String safePaymentId = HtmlUtils.htmlEscape(String.valueOf(r.getPaymentAttemptId()));
        String safeInvoiceId = HtmlUtils.htmlEscape(String.valueOf(r.getInvoiceId()));
        String checkoutRow = StringUtils.hasText(r.getCheckoutRequestId())
                ? tableRow("Checkout Request ID", HtmlUtils.htmlEscape(r.getCheckoutRequestId()))
                : "";

        return """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport" content="width=device-width, initial-scale=1.0">
                    <title>Payment Receipt %s</title>
                </head>
                <body style="margin:0;padding:0;background-color:#f1f5f9;font-family:Arial,Helvetica,sans-serif;">
                    <div style="max-width:600px;margin:30px auto;background-color:#ffffff;border-radius:12px;overflow:hidden;border:1px solid #e2e8f0;">
                        <div style="background-color:#0f172a;padding:30px 25px;text-align:center;">
                            <h1 style="margin:0;color:#ffffff;font-size:28px;letter-spacing:2px;">PROJECT X</h1>
                            <p style="color:#cbd5e1;font-size:13px;margin:8px 0 0;">Property &amp; Tenancy Management</p>
                        </div>
                        <div style="padding:32px;color:#334155;line-height:1.6;">
                            <h2 style="color:#0f172a;margin-top:0;">Payment Receipt</h2>
                            <p>Hello <strong>%s</strong>,</p>
                            <p>Your payment has been received and verified. A PDF copy of your official receipt is attached to this email.</p>

                            <div style="background-color:#f0fdf4;border-left:4px solid #16a34a;padding:18px;margin:22px 0;border-radius:6px;">
                                <p style="margin:0;color:#166534;font-weight:bold;">Payment Confirmed</p>
                                <p style="margin:8px 0 0;font-size:22px;color:#0f172a;font-weight:bold;">%s</p>
                                <p style="margin:6px 0 0;font-size:13px;color:#334155;">Receipt No: <strong>%s</strong></p>
                            </div>

                            <table style="width:100%%;border-collapse:collapse;font-size:13px;margin:20px 0;">
                                %s
                                %s
                                %s
                                %s
                                %s
                                %s
                                %s
                                %s
                                %s
                                %s
                                %s
                            </table>

                            <p style="font-size:13px;color:#64748b;margin-top:20px;">
                                Please retain the attached PDF receipt for your financial records.
                            </p>
                            <p>Kind regards,<br><strong>The Project X Team</strong></p>
                        </div>
                        <div style="background-color:#0f172a;padding:20px;text-align:center;color:#cbd5e1;font-size:12px;">
                            <p style="margin:0;">&copy; %d Project X. All rights reserved.</p>
                            <p style="margin:8px 0 0;">This is an automated payment receipt notification.</p>
                        </div>
                    </div>
                </body>
                </html>
                """.formatted(
                safeReceiptNo,
                safeName,
                safeAmount,
                safeReceiptNo,
                tableRow("Full Name", safeName),
                tableRow(txRefLabel, safeTxRef),
                tableRow("Payment Method", safeMethod),
                tableRow("Purpose", safePurpose),
                tableRow("Transaction Time (EAT)", safeTxTimeEat),
                tableRow("Transaction Time (UTC)", safeTxTimeUtc),
                tableRow("Property", safeProperty),
                tableRow("Unit", safeUnit),
                tableRow("Phone Number", safePhone),
                checkoutRow,
                tableRow("Payment Attempt ID", safePaymentId) + tableRow("Invoice ID", safeInvoiceId),
                Year.now().getValue()
        );
    }

    private String tableRow(String label, String value) {
        return "<tr>"
                + "<td style=\"padding:8px 10px;border-bottom:1px solid #e2e8f0;color:#475569;font-weight:bold;width:42%;\">"
                + HtmlUtils.htmlEscape(label) + "</td>"
                + "<td style=\"padding:8px 10px;border-bottom:1px solid #e2e8f0;color:#0f172a;\">"
                + value + "</td>"
                + "</tr>";
    }

    private String buildPropertyDisplay(Receipt r) {
        String name = safeOrNA(r.getPropertyName());
        if (StringUtils.hasText(r.getPropertyCode())) {
            return name + " (" + r.getPropertyCode().trim() + ")";
        }
        return name;
    }

    private String formatEnum(String raw) {
        return StringUtils.hasText(raw) ? raw.trim().replace('_', ' ') : "N/A";
    }

    private String safeOrNA(String value) {
        return StringUtils.hasText(value) ? value.trim() : "N/A";
    }
}
