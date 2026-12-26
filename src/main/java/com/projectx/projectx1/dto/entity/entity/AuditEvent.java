package com.projectx.projectx1.dto.entity.entity;

import module java.base;
import com.projectx.projectx1.dto.UserRole;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.Immutable;

/**
 * Immutable audit log entry capturing actor, state transition, timestamps, snapshots, and correlation ID.
 */
@Entity
@Immutable
@Table(name = "audit_events", indexes = {
        @Index(name = "idx_audit_record", columnList = "recordType, recordId"),
        @Index(name = "idx_audit_property", columnList = "propertyId, occurredAtUtc")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuditEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false, length = 60)
    private String recordType;
    @Column(nullable = false)
    private UUID recordId;
    @Column(length = 40)
    private String priorState;
    @Column(nullable = false, length = 40)
    private String newState;
    @Column(nullable = false)
    private Instant occurredAtUtc;
    private UUID actorId;
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private UserRole actorRole;
    private UUID propertyId;
    @Column(length = 500)
    private String reason;
    @Column(length = 100)
    private String action;
    @Column(columnDefinition = "TEXT")
    private String beforeJson;
    @Column(columnDefinition = "TEXT")
    private String afterJson;
    private Long recordVersion;
    @Column(length = 100)
    private String correlationId;
}