package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "listing_versions")
@Getter
@Setter
@Builder @NoArgsConstructor
@AllArgsConstructor
public class ListingVersion {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(nullable = false) private UUID unitId;
    @Column(nullable = false) private UUID propertyId;
    @Column(nullable = false) private int versionNo;
    @Column(nullable = false) private long rentMinor;
    @Column(nullable = false) private long depositMinor;
    @Column(nullable = false, length = 3) private String currency;
    @Column(nullable = false) private UUID submittedBy;
    private UUID decidedBy;
    @Column(nullable = false, length = 30) private String status; // SUBMITTED, APPROVED, REJECTED, CHANGES_REQUESTED, SUPERSEDED
    private String reason;
    @Column(nullable = false) private Instant createdAt;
}