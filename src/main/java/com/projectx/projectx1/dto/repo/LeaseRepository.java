package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.LeaseStatus;
import com.projectx.projectx1.dto.entity.entity.Lease;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting Lease entities.
 */
public interface LeaseRepository extends JpaRepository<Lease, UUID> {
    List<Lease> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    List<Lease> findByStatusInAndOfferExpiresAtBefore(Collection<LeaseStatus> statuses,
                                                       java.time.Instant cutoff);

    boolean existsByUnitIdAndStatusIn(UUID unitId, Collection<LeaseStatus> statuses);

    boolean existsByUnitIdAndTenantIdAndStatusAndSignedOfferAtIsNotNull(
            UUID unitId, UUID tenantId, LeaseStatus status);

    List<Lease> findByStatusAndOfferExpiresAtBeforeAndSignedOfferAtIsNull(
            LeaseStatus status, java.time.Instant cutoff);
}
