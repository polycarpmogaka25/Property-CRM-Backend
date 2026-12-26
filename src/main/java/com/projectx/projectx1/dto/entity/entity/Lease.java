package com.projectx.projectx1.dto.entity.entity;

import com.projectx.projectx1.dto.LeaseStatus;
import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Represents a lease agreement lifecycle from offer creation and signing through handover, notice, and settlement.
 */
@Entity
@Table(name = "leases", indexes = {
        @Index(name = "idx_lease_unit_status", columnList = "unit_id, status"),
        @Index(name = "idx_lease_tenant", columnList = "tenant_id")
})
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class Lease {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Version
    private Long version;
    @Column(name = "unit_id", nullable = false)
    private UUID unitId;
    @Column(name = "property_id", nullable = false)
    private UUID propertyId;
    @Column(name = "tenant_id", nullable = false)
    private UUID tenantId;
    @Column(name = "previous_lease_id")
    private UUID previousLeaseId;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 25)
    private LeaseStatus status;
    @Column(nullable = false)
    private long rentMinor;
    @Column(nullable = false)
    private long depositMinor;
    @Column(nullable = false, length = 3)
    private String currency;
    @Column(nullable = false)
    private LocalDate startDate;
    @Column(nullable = false)
    private LocalDate endDate;
    @Column(nullable = false)
    private Instant offerExpiresAt;
    private Instant signedOfferAt;
    @Column(length = 25)
    private String handoverStatus;
    @Column(length = 1000)
    private String handoverEvidence;
    @Column(length = 500)
    private String witnessNotes;
    private Instant noticeSubmittedAt;
    private Instant noticeAcknowledgedAt;
    @Column(length = 25)
    private String departureInspectionStatus;
    @Column(length = 1000)
    private String departureEvidence;
    private Instant clearanceConfirmedAt;
    private Instant settlementIssuedAt;
    @Column(nullable = false)
    private Instant createdAt;
    @Column(nullable = false)
    private Instant updatedAt;

    @PrePersist
    protected void onCreate() {
        Instant now = Instant.now();
        createdAt = now;
        updatedAt = now;
    }

    @PreUpdate
    protected void onUpdate() {
        updatedAt = Instant.now();
    }
}
