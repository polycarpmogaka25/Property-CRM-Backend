package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.UnitHold;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

import com.projectx.projectx1.dto.entity.entity.UnitHold;

import java.time.Instant;
import java.util.Collection;

public interface UnitHoldRepository extends JpaRepository<UnitHold, UUID> {
    Optional<UnitHold> findFirstByUnitIdAndStatusIn(UUID unitId, Collection<String> statuses);
    List<UnitHold> findByStatusInAndExpiresAtBefore(Collection<String> statuses, Instant cutoff);
}