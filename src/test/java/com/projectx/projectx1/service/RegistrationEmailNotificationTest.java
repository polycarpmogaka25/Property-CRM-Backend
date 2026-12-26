package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UserRole;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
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
            doAnswer(invocation -> {
                deliveryThread.set(Thread.currentThread());
                emailSent.countDown();
                return null;
            }).when(sender).send(any(SimpleMailMessage.class));

            context.getBean(RegistrationEmailNotification.class)
                    .sendWelcomeEmail(new UserRegisteredEvent("polycarpmogaka16@gmail.com", "Riley Tenant", UserRole.TENANT));

            assertTrue(emailSent.await(5, TimeUnit.SECONDS));
            assertNotEquals(Thread.currentThread(), deliveryThread.get());
        }
    }

    @Test
    void sendsPersonalizedWelcomeEmailWhenSmtpIsConfigured() {
        var sender = mock(JavaMailSender.class);
        @SuppressWarnings("unchecked")
        var senders = (ObjectProvider<JavaMailSender>) mock(ObjectProvider.class);
        when(senders.getIfAvailable()).thenReturn(sender);
        var notification = new RegistrationEmailNotification(senders, "welcome@example.test", "smtp.example.test");

        notification.sendWelcomeEmail(new UserRegisteredEvent("polycarpmogaka16@gmail.com", "Riley Tenant", UserRole.TENANT));

        var message = org.mockito.ArgumentCaptor.forClass(SimpleMailMessage.class);
        verify(sender).send(message.capture());
        assertEquals("welcome@example.test", message.getValue().getFrom());
        assertEquals("polycarpmogaka16@gmail.com", message.getValue().getTo()[0]);
        assertEquals("Welcome to Project X", message.getValue().getSubject());
        org.junit.jupiter.api.Assertions.assertTrue(message.getValue().getText().contains("Riley Tenant"));
        org.junit.jupiter.api.Assertions.assertTrue(message.getValue().getText().contains("TENANT"));
    }

    @Test
    void skipsEmailWhenSmtpIsNotConfigured() {
        @SuppressWarnings("unchecked")
        var senders = (ObjectProvider<JavaMailSender>) mock(ObjectProvider.class);
        var notification = new RegistrationEmailNotification(senders, "welcome@example.test", "");

        notification.sendWelcomeEmail(new UserRegisteredEvent("polycarpmogaka16@gmail.com", "Riley Tenant", UserRole.TENANT));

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
            return new RegistrationEmailNotification(mailSenders, "welcome@example.test", "smtp.example.test");
        }
    }
}
