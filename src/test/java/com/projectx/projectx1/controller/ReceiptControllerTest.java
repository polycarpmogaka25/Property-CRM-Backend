package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import com.projectx.projectx1.dto.entity.entity.Receipt;
import com.projectx.projectx1.dto.repo.PaymentAttemptRepository;
import com.projectx.projectx1.dto.repo.ReceiptRepository;
import com.projectx.projectx1.dto.repo.UnitRepository;
import com.projectx.projectx1.dto.response.ReceiptResponse;
import com.projectx.projectx1.service.AuthorityService;
import com.projectx.projectx1.service.ReceiptEmailNotification;
import com.projectx.projectx1.service.ReceiptService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.jwt.Jwt;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ReceiptControllerTest {

    private ReceiptRepository receipts;
    private PaymentAttemptRepository payments;
    private UnitRepository units;
    private AuthorityService authority;
    private ReceiptService receiptService;
    private ReceiptEmailNotification emailNotification;
    private ReceiptController controller;

    @BeforeEach
    void setUp() {
        receipts = mock(ReceiptRepository.class);
        payments = mock(PaymentAttemptRepository.class);
        units = mock(UnitRepository.class);
        authority = mock(AuthorityService.class);
        receiptService = mock(ReceiptService.class);
        emailNotification = mock(ReceiptEmailNotification.class);
        controller = new ReceiptController(receipts, payments, units, authority, receiptService, emailNotification);
    }

    @Test
    void downloadsPdfAttachmentForOwningTenant() {
        UUID tenantId = UUID.randomUUID();
        UUID receiptId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        Receipt receipt = Receipt.builder()
                .id(receiptId)
                .receiptNumber("RCT-20261226-001")
                .tenantId(tenantId)
                .unitId(unitId)
                .build();
        byte[] pdfBytes = "%PDF-1.4\n%%EOF\n".getBytes();
        var jwt = mock(Jwt.class);
        var auth = mock(Authentication.class);

        when(authority.userId(jwt)).thenReturn(tenantId);
        when(authority.isAdmin(auth)).thenReturn(false);
        when(receipts.findById(receiptId)).thenReturn(Optional.of(receipt));
        when(receiptService.generatePdf(receipt)).thenReturn(pdfBytes);
        when(receiptService.buildAttachmentFilename(receipt)).thenReturn("receipt-RCT-20261226-001.pdf");

        var response = controller.downloadPdf(receiptId, jwt, auth);

        assertEquals(200, response.getStatusCode().value());
        assertEquals(MediaType.APPLICATION_PDF, response.getHeaders().getContentType());
        assertEquals("attachment; filename=\"receipt-RCT-20261226-001.pdf\"",
                response.getHeaders().getFirst("Content-Disposition"));
        assertArrayEquals(pdfBytes, (byte[]) response.getBody());
    }

    @Test
    void deniesAccessToUnrelatedTenant() {
        UUID ownerId = UUID.randomUUID();
        UUID otherId = UUID.randomUUID();
        UUID receiptId = UUID.randomUUID();
        UUID unitId = UUID.randomUUID();
        Receipt receipt = Receipt.builder()
                .id(receiptId)
                .tenantId(ownerId)
                .unitId(unitId)
                .build();
        var jwt = mock(Jwt.class);
        var auth = mock(Authentication.class);

        when(authority.userId(jwt)).thenReturn(otherId);
        when(authority.isAdmin(auth)).thenReturn(false);
        when(authority.role(jwt)).thenReturn(UserRole.TENANT);
        when(receipts.findById(receiptId)).thenReturn(Optional.of(receipt));
        when(units.findById(unitId)).thenReturn(Optional.empty());

        var response = controller.getOne(receiptId, jwt, auth);

        assertEquals(403, response.getStatusCode().value());
    }

    @Test
    void sharesReceiptToProvidedRecipientEmail() {
        UUID tenantId = UUID.randomUUID();
        UUID receiptId = UUID.randomUUID();
        Receipt receipt = Receipt.builder()
                .id(receiptId)
                .receiptNumber("RCT-20261226-002")
                .tenantId(tenantId)
                .unitId(UUID.randomUUID())
                .email("owner@example.com")
                .emailStatus("PENDING")
                .build();
        Receipt updated = Receipt.builder()
                .id(receiptId)
                .receiptNumber("RCT-20261226-002")
                .tenantId(tenantId)
                .unitId(receipt.getUnitId())
                .email("owner@example.com")
                .emailRecipient("accountant@example.com")
                .emailStatus("SENT")
                .emailedAt(Instant.now())
                .build();
        var jwt = mock(Jwt.class);
        var auth = mock(Authentication.class);

        when(authority.userId(jwt)).thenReturn(tenantId);
        when(authority.isAdmin(auth)).thenReturn(false);
        when(receipts.findById(receiptId)).thenReturn(Optional.of(receipt));
        when(emailNotification.sendAndRecord(receipt, "accountant@example.com")).thenReturn(updated);

        var response = controller.shareByEmail(
                receiptId,
                new ReceiptController.ShareReceiptEmailRequest("accountant@example.com"),
                jwt,
                auth);

        assertEquals(200, response.getStatusCode().value());
        ReceiptResponse body = (ReceiptResponse) response.getBody();
        assertNotNull(body);
        assertEquals("SENT", body.emailStatus());
        assertEquals("accountant@example.com", body.emailRecipient());
    }

    @Test
    void returnsConflictWhenPaymentNotCompleted() {
        UUID tenantId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        PaymentAttempt pending = PaymentAttempt.builder()
                .id(paymentId)
                .tenantId(tenantId)
                .unitId(UUID.randomUUID())
                .status("PENDING")
                .build();
        var jwt = mock(Jwt.class);
        var auth = mock(Authentication.class);

        when(authority.userId(jwt)).thenReturn(tenantId);
        when(authority.isAdmin(auth)).thenReturn(false);
        when(payments.findById(paymentId)).thenReturn(Optional.of(pending));

        var response = controller.getByPayment(paymentId, jwt, auth);

        assertEquals(409, response.getStatusCode().value());
    }
}
