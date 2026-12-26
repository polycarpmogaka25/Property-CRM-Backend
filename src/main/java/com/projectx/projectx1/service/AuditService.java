package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.entity.AuditEvent;
import com.projectx.projectx1.dto.repo.AuditEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

/**
 * Persists structured audit trail events for state transitions and sensitive actions across the system.
 */
@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditEventRepository repo;

    public void record(String recordType, UUID recordId, String priorState, String newState,
                       UUID actorId, UserRole role, UUID propertyId, String reason, Long version) {
        recordChange(recordType, recordId, null, priorState, newState, null, null,
                actorId, role, propertyId, reason, version);
    }

    public void recordChange(String recordType, UUID recordId, String action,
                             String priorState, String newState, String beforeJson, String afterJson,
                             UUID actorId, UserRole role, UUID propertyId, String reason, Long version) {
        repo.save(AuditEvent.builder()
                .recordType(recordType)
                .recordId(recordId)
                .action(action)
                .priorState(priorState)
                .newState(newState)
                .beforeJson(beforeJson)
                .afterJson(afterJson)
                .occurredAtUtc(Instant.now())
                .actorId(actorId)
                .actorRole(role)
                .propertyId(propertyId)
                .reason(reason)
                .recordVersion(version)
                .correlationId(UUID.randomUUID().toString())
                .build());
    }
}