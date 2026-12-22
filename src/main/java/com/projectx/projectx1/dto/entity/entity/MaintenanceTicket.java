package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Table;
import jakarta.persistence.Id;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "maintenance_tickets")
@Getter
@Setter
@Builder @NoArgsConstructor
@AllArgsConstructor
public class MaintenanceTicket {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Version private Long version;
    @Column(nullable = false) private UUID unitId;
    @Column(nullable = false) private UUID propertyId;
    @Column(nullable = false) private UUID tenantId;
    @Column(nullable = false) private UUID assignedTo;
    private UUID parentTicketId; // Linked recurrence ticket (QA10)
    private UUID duplicateOfId;
    @Column(nullable = false, length = 40) private String category;
    @Column(nullable = false, length = 20) private String priority; // EMERGENCY, HIGH, NORMAL, LOW
    @Column(nullable = false, length = 1000) private String description;
    private String photoUrls;
    private String accessWindow;
    @Column(nullable = false, length = 20) private String status; // OPEN, IN_PROGRESS, RESOLVED, CLOSED
    private String closureReason; // RESOLVED, DUPLICATE, WITHDRAWN, DECLINED, REFERRED
    private UUID closedBy;
    private String tenantFeedback;
    @Column(nullable = false) private Instant dueAt;
    @Column(nullable = false) private Instant createdAt;
}