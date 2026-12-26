package com.projectx.projectx1.dto.entity.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;
import java.util.UUID;

/**
 * Tracks an agent commission claim or reversal generated for a lease in minor currency units.
 */
@Entity
@Table(name = "agent_commission_claims", indexes = @Index(name = "idx_commission_lease", columnList = "lease_id"))
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AgentCommissionClaim {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(name = "lease_id", nullable = false)
    private UUID leaseId;
    @Column(name = "agent_id", nullable = false)
    private UUID agentId;
    @Column(name = "property_id", nullable = false)
    private UUID propertyId;
    @Column(nullable = false)
    private long amountMinor;
    @Column(length = 20, nullable = false)
    private String status;
    @Column(name = "reversal_of_id")
    private UUID reversalOfId;
    @Column(nullable = false)
    private Instant createdAt;
}
