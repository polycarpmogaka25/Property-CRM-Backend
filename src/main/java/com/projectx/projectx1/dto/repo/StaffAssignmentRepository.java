package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.StaffAssignment;

import java.util.List;

public interface StaffAssignmentRepository extends JpaRepository<StaffAssignment, UUID> {
    Optional<StaffAssignment> findFirstByUserIdAndPropertyIdAndActiveTrue(UUID userId, UUID propertyId);
    List<StaffAssignment> findByUserIdAndActiveTrue(UUID userId);
}