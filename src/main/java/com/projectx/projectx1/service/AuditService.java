package com.projectx.projectx1.service;

import com.projectx.projectx1.dto.UserRole;
import com.projectx.projectx1.dto.entity.entity.AuditEvent;
import com.projectx.projectx1.dto.repo.AuditEventRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AuditService {

    private final AuditEventRepository repo;

    public void record(String recordType, UUID recordId, String priorState, String newState,
                       UUID actorId, UserRole role, UUID propertyId, String reason, Long version) {
        repo.save(AuditEvent.builder()
                .recordType(recordType)
                .recordId(recordId)
                .priorState(priorState)
                .newState(newState)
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