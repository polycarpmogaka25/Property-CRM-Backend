package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.AuditEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting AuditEvent entities.
 */
public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {
    List<AuditEvent> findByRecordTypeAndRecordIdOrderByOccurredAtUtcDesc(String recordType, UUID recordId);

    List<AuditEvent> findByPropertyIdOrderByOccurredAtUtcDesc(UUID propertyId);
}