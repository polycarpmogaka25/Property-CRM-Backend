package com.projectx.projectx1.dto.repo;

import org.springframework.data.jpa.repository.JpaRepository;

import com.projectx.projectx1.dto.entity.entity.UnitHold;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UnitHoldRepository extends JpaRepository<UnitHold, UUID> {
    Optional<UnitHold> findFirstByUnitIdAndStatusIn(UUID unitId, Collection<String> statuses);
    List<UnitHold> findByStatusInAndExpiresAtBefore(Collection<String> statuses, Instant cutoff);
}