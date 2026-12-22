package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity @Table(name = "vacation_notices")
@Getter @Setter
@Builder @NoArgsConstructor @AllArgsConstructor
public class VacationNotice {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Version private Long version; // Prevents concurrent withdrawal vs completion race (QA12)
    @Column(nullable = false) private UUID unitId;
    @Column(nullable = false) private UUID propertyId;
    @Column(nullable = false) private UUID tenantId;
    @Column(nullable = false) private LocalDate intendedMoveOutDate;
    @Column(nullable = false) private boolean shortNotice; // true if < 30 calendar days (QA11)
    @Column(nullable = false, length = 500) private String reason;
    private String forwardingContact;
    @Column(nullable = false, length = 30) private String status; // SUBMITTED, ACKNOWLEDGED, INSPECTION_SCHEDULED, COMPLETED, WITHDRAWN
    @Column(nullable = false) private Instant createdAt;
}