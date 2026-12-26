package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.UnitHold;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting UnitHold entities.
 */
public interface UnitHoldRepository extends JpaRepository<UnitHold, UUID> {
    Optional<UnitHold> findFirstByUnitIdAndStatusIn(UUID unitId, Collection<String> statuses);

    List<UnitHold> findByStatusInAndExpiresAtBefore(Collection<String> statuses, Instant cutoff);

    boolean existsByUnitIdAndTenantIdNotAndStatusIn(UUID unitId, UUID tenantId,
                                                     Collection<String> statuses);

    boolean existsByUnitIdAndTenantIdNotAndStatusInAndExpiresAtAfter(
            UUID unitId, UUID tenantId, Collection<String> statuses, Instant expiresAt);
}