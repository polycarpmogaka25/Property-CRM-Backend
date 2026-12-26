package com.projectx.projectx1.controller;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.entity.ReconciliationCase;
import com.projectx.projectx1.dto.repo.ReconciliationCaseRepository;
import com.projectx.projectx1.service.AuditService;
import com.projectx.projectx1.service.AuthorityService;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

/**
 * Unit tests for listing and resolving cases in {@link ReconciliationController}.
 */
class ReconciliationControllerTest {

    @Test
    void listOpenNormalizesStatus() {
        ReconciliationCaseRepository repository = mock(ReconciliationCaseRepository.class);
        ReconciliationController controller = new ReconciliationController(
                repository, mock(AuthorityService.class), mock(AuditService.class));
        when(repository.findByStatusOrderByDueAtAsc("OPEN")).thenReturn(List.of());

        var result = controller.listOpen("open");

        assertEquals(List.of(), result);
    }

    @Test
    void resolvesOpenCaseAndWritesAudit() {
        ReconciliationCaseRepository repository = mock(ReconciliationCaseRepository.class);
        AuthorityService authority = mock(AuthorityService.class);
        AuditService audit = mock(AuditService.class);
        ReconciliationController controller = new ReconciliationController(
                repository, authority, audit);
        UUID caseId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID propertyId = UUID.randomUUID();
        ReconciliationCase reconciliationCase = ReconciliationCase.builder()
                .id(caseId)
                .propertyId(propertyId)
                .status("OPEN")
                .version(2L)
                .build();
        when(repository.findById(caseId)).thenReturn(Optional.of(reconciliationCase));
        when(authority.userId(any(Jwt.class))).thenReturn(userId);
        when(authority.role(any(Jwt.class))).thenReturn(UserRole.ADMIN);
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256")
                .subject(userId.toString()).build();

        var result = controller.resolve(caseId,
                new ReconciliationController.ResolveReconRequest("matched", "Receipt confirmed"),
                jwt);

        assertEquals(200, result.getStatusCode().value());
        assertEquals("MATCHED", reconciliationCase.getStatus());
        assertEquals(userId, reconciliationCase.getResolvedBy());
        verify(repository).save(reconciliationCase);
        verify(audit).record("RECONCILIATION", caseId, "OPEN", "MATCHED",
                userId, UserRole.ADMIN, propertyId, "Receipt confirmed", 2L);
    }

    @Test
    void rejectsInvalidResolutionOutcome() {
        ReconciliationCaseRepository repository = mock(ReconciliationCaseRepository.class);
        ReconciliationController controller = new ReconciliationController(
                repository, mock(AuthorityService.class), mock(AuditService.class));
        UUID caseId = UUID.randomUUID();
        ReconciliationCase reconciliationCase = ReconciliationCase.builder()
                .id(caseId)
                .status("OPEN")
                .build();
        when(repository.findById(caseId)).thenReturn(Optional.of(reconciliationCase));
        Jwt jwt = Jwt.withTokenValue("token").header("alg", "HS256")
                .subject(UUID.randomUUID().toString()).build();

        var result = controller.resolve(caseId,
                new ReconciliationController.ResolveReconRequest("UNKNOWN", "Bad outcome"),
                jwt);

        assertEquals(400, result.getStatusCode().value());
        verify(repository, never()).save(any());
    }
}
