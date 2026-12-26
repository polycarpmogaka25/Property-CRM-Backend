package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.MaintenanceStatus;
import com.projectx.projectx1.dto.entity.MaintenanceRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting MaintenanceRequest entities.
 */
@Repository
public interface MaintenanceRequestRepository extends JpaRepository<MaintenanceRequest, UUID> {

    @Query("""
                SELECT m FROM MaintenanceRequest m
                WHERE m.tenant.id = :userId
                   OR m.unit.property.caretaker.id = :userId
                   OR m.unit.property.agent.id = :userId
                   OR m.unit.property.landlord.id = :userId
                ORDER BY m.createdAt DESC
            """)
    List<MaintenanceRequest> findAllVisibleToUser(@Param("userId") UUID userId);

    List<MaintenanceRequest> findAllByUnitIdAndStatusNot(UUID unitId, MaintenanceStatus status);
}