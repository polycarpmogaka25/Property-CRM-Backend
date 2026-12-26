package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.entity.AuditEvent;
import com.projectx.projectx1.dto.entity.entity.ReconciliationCase;
import com.projectx.projectx1.dto.repo.AuditEventRepository;
import com.projectx.projectx1.dto.repo.ReconciliationCaseRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class AuditQueueControllerTest {

    private AuditEventRepository auditRepo;
    private ReconciliationCaseRepository reconRepo;
    private AuthorityService authority;
    private AuditService auditService;
    private AuditQueueController controller;

    @BeforeEach
    void setUp() {
        auditRepo = mock(AuditEventRepository.class);
        reconRepo = mock(ReconciliationCaseRepository.class);
        authority = mock(AuthorityService.class);
        auditService = mock(AuditService.class);
        controller = new AuditQueueController(auditRepo, reconRepo, authority, auditService);
    }

    @Test
    void overviewWithoutPropertyIdReturnsAllEventsAndAuditsExport() {
        var adminId = UUID.randomUUID();
        var jwt = mock(Jwt.class);
        when(authority.userId(jwt)).thenReturn(adminId);
        when(authority.role(jwt)).thenReturn(UserRole.ADMIN);
        when(reconRepo.findByStatusOrderByDueAtAsc("OPEN")).thenReturn(List.of(new ReconciliationCase()));
        when(auditRepo.findAll()).thenReturn(List.of(new AuditEvent(), new AuditEvent()));

        var result = controller.overview(null, jwt);

        assertEquals(1, result.get("openReconciliationCount"));
        assertEquals(2, ((List<?>) result.get("auditEvents")).size());
        verify(auditService).record(eq("AUDIT_EXPORT"), any(), eq("QUERY"), eq("EXPORTED"),
                eq(adminId), eq(UserRole.ADMIN), isNull(), eq("rows=2"), eq(0L));
    }

    @Test
    void overviewWithPropertyIdFiltersEventsByProperty() {
        var adminId = UUID.randomUUID();
        var propertyId = UUID.randomUUID();
        var jwt = mock(Jwt.class);
        when(authority.userId(jwt)).thenReturn(adminId);
        when(authority.role(jwt)).thenReturn(UserRole.ADMIN);
        when(reconRepo.findByStatusOrderByDueAtAsc("OPEN")).thenReturn(List.of());
        when(auditRepo.findByPropertyIdOrderByOccurredAtUtcDesc(propertyId)).thenReturn(List.of(new AuditEvent()));

        var result = controller.overview(propertyId, jwt);

        assertEquals(0, result.get("openReconciliationCount"));
        assertEquals(1, ((List<?>) result.get("auditEvents")).size());
        verify(auditRepo).findByPropertyIdOrderByOccurredAtUtcDesc(propertyId);
        verify(auditRepo, never()).findAll();
    }
}
