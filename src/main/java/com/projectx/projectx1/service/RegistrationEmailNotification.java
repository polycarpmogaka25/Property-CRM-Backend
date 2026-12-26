package com.projectx.projectx1.service;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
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
import java.time.Year;

/**
 * Asynchronously sends a welcome email after a user registration transaction commits.
 */
@Slf4j
@Component
public class RegistrationEmailNotification {

    private final ObjectProvider<JavaMailSender> mailSenders;
    private final String fromAddress;
    private final String mailHost;
    private final String senderName;

    public RegistrationEmailNotification(
            ObjectProvider<JavaMailSender> mailSenders,

            @Value("${spring.mail.username:}")
            String fromAddress,

            @Value("${spring.mail.host:}")
            String mailHost,

            @Value("${app.notifications.email.sender-name:Project X}")
            String senderName) {

        this.mailSenders = mailSenders;
        this.fromAddress = fromAddress;
        this.mailHost = mailHost;
        this.senderName = senderName;
    }

    @Async
    @TransactionalEventListener(
            phase = TransactionPhase.AFTER_COMMIT
    )
    public void sendWelcomeEmail(UserRegisteredEvent event) {

        if (!StringUtils.hasText(mailHost)) {
            log.warn("Registration email skipped. SMTP host is missing.");
            return;
        }

        if (!StringUtils.hasText(fromAddress)) {
            log.warn("Registration email skipped. Sender email is missing.");
            return;
        }

        if (event == null || !StringUtils.hasText(event.email())) {
            log.warn("Registration email skipped. Recipient is missing.");
            return;
        }

        JavaMailSender sender = mailSenders.getIfAvailable();

        if (sender == null) {
            log.warn("Registration email skipped. JavaMailSender unavailable.");
            return;
        }

        try {

            log.info("Preparing registration welcome email.");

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

            helper.setTo(event.email().trim());

            helper.setSubject("Welcome to Project X!");

            String fullName = StringUtils.hasText(event.fullName())
                    ? event.fullName().trim()
                    : "Valued Customer";

            String role = event.role() != null
                    ? event.role().toString().replace('_', ' ')
                    : "User";

            String plainText = buildPlainText(fullName, role);

            String htmlContent = buildHtmlContent(fullName, role);

            helper.setText(plainText, htmlContent);

            sender.send(message);

            log.info("Registration email accepted by SMTP server.");

        } catch (MailAuthenticationException exception) {

            log.error(
                    "Gmail authentication failed. Check MAIL_USERNAME, "
                            + "MAIL_PASSWORD and Google App Password settings."
            );

        } catch (MailException exception) {

            log.error(
                    "Registration email delivery failed. Error type: {}",
                    exception.getClass().getSimpleName()
            );

        } catch (Exception exception) {

            log.error(
                    "Unable to prepare registration email. Error type: {}",
                    exception.getClass().getSimpleName()
            );
        }
    }

    private String buildPlainText(String fullName, String role) {

        return """
                Hello %s,

                Welcome to Project X!

                Your account has been created successfully.

                Account type: %s

                You can now sign in using your registered
                email address.

                If you did not create this account, please
                contact our support team immediately.

                Kind regards,
                Project X Team

                © %d Project X. All rights reserved.
                """.formatted(
                fullName,
                role,
                Year.now().getValue()
        );
    }

    private String buildHtmlContent(String fullName, String role) {

        String safeName = HtmlUtils.htmlEscape(fullName);
        String safeRole = HtmlUtils.htmlEscape(role);

        return """
                <!DOCTYPE html>
                <html lang="en">

                <head>
                    <meta charset="UTF-8">
                    <meta name="viewport"
                          content="width=device-width, initial-scale=1.0">
                    <title>Welcome to Project X</title>
                </head>

                <body style="
                    margin:0;
                    padding:0;
                    background-color:#f1f5f9;
                    font-family:Arial,Helvetica,sans-serif;">

                    <div style="
                        max-width:600px;
                        margin:30px auto;
                        background-color:#ffffff;
                        border-radius:12px;
                        overflow:hidden;
                        border:1px solid #e2e8f0;">

                        <div style="
                            background-color:#0f172a;
                            padding:35px 25px;
                            text-align:center;">

                            <h1 style="
                                margin:0;
                                color:#ffffff;
                                font-size:30px;
                                letter-spacing:2px;">

                                PROJECT X

                            </h1>

                            <p style="
                                color:#cbd5e1;
                                font-size:14px;
                                margin:10px 0 0;">

                                Property & Tenancy Management

                            </p>

                        </div>

                        <div style="
                            padding:35px;
                            color:#334155;
                            line-height:1.7;">

                            <h2 style="
                                color:#0f172a;
                                margin-top:0;">

                                Welcome to Project X!

                            </h2>

                            <p>Hello <strong>%s</strong>,</p>

                            <p>
                                We are delighted to welcome you
                                to Project X.
                            </p>

                            <p>
                                Your account has been created
                                successfully.
                            </p>

                            <div style="
                                background-color:#f0fdf4;
                                border-left:4px solid #16a34a;
                                padding:18px;
                                margin:25px 0;
                                border-radius:6px;">

                                <p style="
                                    margin:0;
                                    color:#166534;
                                    font-weight:bold;">

                                    Registration Successful

                                </p>

                                <p style="margin:10px 0 0;">

                                    Account Type:
                                    <strong>%s</strong>

                                </p>

                            </div>

                            <p>
                                You can now sign in using your
                                registered email address and access
                                the services available to your account.
                            </p>

                            <div style="
                                background-color:#f8fafc;
                                border:1px solid #e2e8f0;
                                padding:18px;
                                border-radius:8px;
                                margin:25px 0;">

                                <strong style="color:#0f172a;">
                                    Security Reminder
                                </strong>

                                <p style="
                                    font-size:14px;
                                    margin-bottom:0;">

                                    Never share your password or
                                    verification codes with anyone.
                                    If you did not create this account,
                                    please contact our support team
                                    immediately.

                                </p>

                            </div>

                            <p>
                                Thank you for choosing Project X.
                            </p>

                            <p>
                                Kind regards,<br>
                                <strong>The Project X Team</strong>
                            </p>

                        </div>

                        <div style="
                            background-color:#0f172a;
                            padding:22px;
                            text-align:center;
                            color:#cbd5e1;
                            font-size:12px;">

                            <p style="margin:0;">
                                © %d Project X. All rights reserved.
                            </p>

                            <p style="margin:10px 0 0;">
                                This is an automated notification.
                            </p>

                        </div>

                    </div>

                </body>
                </html>
                """.formatted(
                safeName,
                safeRole,
                Year.now().getValue()
        );
    }
}