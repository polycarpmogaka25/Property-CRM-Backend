package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity @Table(name = "repair_quotes")
@Getter
@Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class RepairQuote {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(nullable = false) private UUID ticketId;
    @Column(nullable = false) private UUID submittedBy;
    @Column(nullable = false) private String supplier;
    @Column(nullable = false) private long totalMinor;
    @Column(nullable = false, length = 15) private String payer; // LANDLORD, TENANT
    private boolean tenantConsented;
    @Column(nullable = false) private Instant validUntil;
    private UUID decidedBy;
    @Column(nullable = false, length = 20) private String status; // PENDING, APPROVED, REJECTED, EXPIRED, SUPERSEDED
    private String decisionReason;
}