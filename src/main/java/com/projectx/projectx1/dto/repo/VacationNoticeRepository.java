package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.VacationNotice;

import java.util.Collection;
import java.util.List;

interface VacationNoticeRepository extends JpaRepository<VacationNotice, UUID> {
    boolean existsByTenantIdAndUnitIdAndStatusIn(UUID tenantId, UUID unitId, Collection<String> statuses);
    List<VacationNotice> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}