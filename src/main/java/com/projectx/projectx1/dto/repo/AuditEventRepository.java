package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.AuditEvent;

import java.util.List;

public interface AuditEventRepository extends JpaRepository<AuditEvent, UUID> {
    List<AuditEvent> findByRecordTypeAndRecordIdOrderByOccurredAtUtcDesc(String recordType, UUID recordId);
    List<AuditEvent> findByPropertyIdOrderByOccurredAtUtcDesc(UUID propertyId);
}