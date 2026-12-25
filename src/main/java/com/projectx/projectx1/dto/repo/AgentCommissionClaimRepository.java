package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.AgentCommissionClaim;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface AgentCommissionClaimRepository extends JpaRepository<AgentCommissionClaim, UUID> {
    boolean existsByLeaseIdAndReversalOfIdIsNull(UUID leaseId);

    boolean existsByReversalOfId(UUID claimId);
}
