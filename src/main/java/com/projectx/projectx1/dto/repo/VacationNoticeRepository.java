package com.projectx.projectx1.dto.repo;

import java.util.Collection;
import java.util.List;

import com.projectx.projectx1.dto.entity.entity.VacationNotice;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface VacationNoticeRepository extends JpaRepository<VacationNotice, UUID> {
    boolean existsByTenantIdAndUnitIdAndStatusIn(UUID tenantId, UUID unitId, Collection<String> statuses);
    List<VacationNotice> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}