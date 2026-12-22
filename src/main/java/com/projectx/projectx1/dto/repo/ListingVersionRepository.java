package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.ListingVersion;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface ListingVersionRepository extends JpaRepository<ListingVersion, UUID> {
    int countByUnitId(UUID unitId);
}