package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.StaffAssignment;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface StaffAssignmentRepository extends JpaRepository<StaffAssignment, UUID> {
    Optional<StaffAssignment> findFirstByUserIdAndPropertyIdAndActiveTrue(UUID userId, UUID propertyId);
    List<StaffAssignment> findByUserIdAndActiveTrue(UUID userId);
}