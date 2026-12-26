package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UserRole;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.EnableAsync;

import java.util.Properties;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for async welcome email delivery in {@link RegistrationEmailNotification}.
 */
class RegistrationEmailNotificationTest {

    @Test
    void sendsWelcomeEmailOnAnotherThread() throws InterruptedException {
        try (var context = new AnnotationConfigApplicationContext(AsyncTestConfiguration.class)) {
            var deliveryThread = new AtomicReference<Thread>();
            var emailSent = new CountDownLatch(1);
            var sender = context.getBean(JavaMailSender.class);
            when(sender.createMimeMessage()).thenAnswer(_ -> new MimeMessage(Session.getInstance(new Properties())));
            doAnswer(_ -> {
                deliveryThread.set(Thread.currentThread());
                emailSent.countDown();
                return null;
            }).when(sender).send(any(MimeMessage.class));

            context.getBean(RegistrationEmailNotification.class)
                    .sendWelcomeEmail(new UserRegisteredEvent("polycarpmogaka16@gmail.com", "Riley Tenant", UserRole.TENANT));

            assertTrue(emailSent.await(5, TimeUnit.SECONDS));
            assertNotEquals(Thread.currentThread(), deliveryThread.get());
        }
    }

    @Test
    void sendsPersonalizedWelcomeEmailWhenSmtpIsConfigured() throws Exception {
        var sender = mock(JavaMailSender.class);
        var mimeMessage = new MimeMessage(Session.getInstance(new Properties()));
        when(sender.createMimeMessage()).thenReturn(mimeMessage);
        @SuppressWarnings("unchecked")
        var senders = (ObjectProvider<JavaMailSender>) mock(ObjectProvider.class);
        when(senders.getIfAvailable()).thenReturn(sender);
        var notification = new RegistrationEmailNotification(senders, "welcome@example.test", "smtp.example.test", "Project X");

        notification.sendWelcomeEmail(new UserRegisteredEvent("polycarpmogaka16@gmail.com", "Riley Tenant", UserRole.TENANT));

        verify(sender).send(mimeMessage);
        assertEquals("polycarpmogaka16@gmail.com", mimeMessage.getAllRecipients()[0].toString());
        assertEquals("Welcome to Project X!", mimeMessage.getSubject());
        assertTrue(mimeMessage.getFrom()[0].toString().contains("welcome@example.test"));
    }

    @Test
    void skipsEmailWhenSmtpIsNotConfigured() {
        @SuppressWarnings("unchecked")
        var senders = (ObjectProvider<JavaMailSender>) mock(ObjectProvider.class);
        var notification = new RegistrationEmailNotification(senders, "welcome@example.test", "", "Project X");

        notification.sendWelcomeEmail(new UserRegisteredEvent("polycarpmogaka16@gmail.com", "Riley Tenant", UserRole.TENANT));

        verifyNoInteractions(senders);
    }

    @Test
    void skipsEmailWhenSenderAddressOrRecipientMissing() {
        @SuppressWarnings("unchecked")
        var senders = (ObjectProvider<JavaMailSender>) mock(ObjectProvider.class);
        var noFrom = new RegistrationEmailNotification(senders, "", "smtp.example.test", "Project X");
        noFrom.sendWelcomeEmail(new UserRegisteredEvent("a@b.com", "Alice", UserRole.TENANT));

        var noRecipient = new RegistrationEmailNotification(senders, "welcome@example.test", "smtp.example.test", "Project X");
        noRecipient.sendWelcomeEmail(new UserRegisteredEvent("", "Alice", UserRole.TENANT));

        verifyNoInteractions(senders);
    }

    @Configuration
    @EnableAsync
    static class AsyncTestConfiguration {
        @Bean
        JavaMailSender javaMailSender() {
            return mock(JavaMailSender.class);
        }

        @Bean
        RegistrationEmailNotification registrationEmailNotification(ObjectProvider<JavaMailSender> mailSenders) {
            return new RegistrationEmailNotification(mailSenders, "welcome@example.test", "smtp.example.test", "Project X");
        }
    }
}
