package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Tracks a workflow maintenance ticket with routing, cost bearer, urgency, recurrence links, and closure metadata.
 */
@Entity
@Table(name = "maintenance_tickets")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MaintenanceTicket {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Version
    private Long version;
    @Column(nullable = false)
    private UUID unitId;
    @Column(nullable = false)
    private UUID propertyId;
    @Column(nullable = false)
    private UUID tenantId;
    @Column(nullable = false)
    private UUID assignedTo;
    private UUID parentTicketId; // Linked recurrence ticket (QA10)
    private UUID duplicateOfId;
    @Column(nullable = false, length = 40)
    private String category;
    @Column(nullable = false, length = 20)
    private String priority; // EMERGENCY, HIGH, NORMAL, LOW
    @Column(name = "cost_bearer", length = 15)
    private String costBearer; // LANDLORD, TENANT, SHARED
    @Column(length = 15)
    private String urgency; // STANDARD, EMERGENCY
    private UUID physicalVerifiedBy;
    @Column(nullable = false, length = 1000)
    private String description;
    private String photoUrls;
    private String accessWindow;
    @Column(nullable = false, length = 20)
    private String status; // OPEN, IN_PROGRESS, RESOLVED, CLOSED
    private String closureReason; // RESOLVED, DUPLICATE, WITHDRAWN, DECLINED, REFERRED
    private UUID closedBy;
    private String tenantFeedback;
    @Column(nullable = false)
    private Instant dueAt;
    @Column(nullable = false)
    private Instant createdAt;
}