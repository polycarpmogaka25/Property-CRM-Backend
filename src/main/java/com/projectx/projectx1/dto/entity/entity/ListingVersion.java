package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Captures a versioned rent and deposit listing proposal submitted for independent review and approval.
 */
@Entity
@Table(name = "listing_versions")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ListingVersion {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID unitId;
    @Column(nullable = false)
    private UUID propertyId;
    @Column(nullable = false)
    private int versionNo;
    @Column(nullable = false)
    private long rentMinor;
    @Column(nullable = false)
    private long depositMinor;
    @Column(nullable = false, length = 3)
    private String currency;
    @Column(nullable = false)
    private UUID submittedBy;
    private UUID decidedBy;
    @Column(nullable = false, length = 30)
    private String status; // SUBMITTED, APPROVED, REJECTED, CHANGES_REQUESTED, SUPERSEDED
    private String reason;
    @Column(nullable = false)
    private Instant createdAt;
}