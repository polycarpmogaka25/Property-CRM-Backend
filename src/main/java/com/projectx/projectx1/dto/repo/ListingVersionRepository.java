package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.ListingVersion;

public interface ListingVersionRepository extends JpaRepository<ListingVersion, UUID> {
    int countByUnitId(UUID unitId);
}