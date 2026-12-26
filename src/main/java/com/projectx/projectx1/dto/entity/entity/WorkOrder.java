package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Represents a technician work order created from a triaged maintenance ticket with cost and evidence tracking.
 */
@Entity
@Table(name = "work_orders")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WorkOrder {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID ticketId;
    @Column(nullable = false)
    private UUID technicianId;
    private long actualCostMinor;
    private String evidenceUrls;
    @Column(nullable = false, length = 25)
    private String status; // OPEN, COMPLETED, REWORK_REQUIRED, CANCELLED
    @Column(nullable = false)
    private Instant createdAt;
}