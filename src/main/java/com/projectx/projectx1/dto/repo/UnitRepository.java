package com.projectx.projectx1.dto.repo;


import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UnitType;
import com.projectx.projectx1.dto.entity.Unit;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface UnitRepository extends JpaRepository<Unit, UUID> {

    // All units for a specific property (Story 1 & 2)
    List<Unit> findAllByPropertyIdOrderByUnitNumberAsc(UUID propertyId);

    // Filter units within a property by status (e.g., AVAILABLE) or type (BEDSITTER, ONE_BEDROOM, etc.)
    List<Unit> findAllByPropertyIdAndStatus(UUID propertyId, UnitStatus status);

    List<Unit> findAllByPropertyIdAndUnitTypeAndStatus(UUID propertyId, UnitType unitType, UnitStatus status);

    // Duplicate check for manual creation or CSV/Excel bulk upload (Story 1)
    boolean existsByPropertyIdAndUnitNumberIgnoreCase(UUID propertyId, String unitNumber);

    Optional<Unit> findByPropertyIdAndUnitNumberIgnoreCase(UUID propertyId, String unitNumber);

    // Units currently reserved by a specific tenant (Story 3 & 4)
    @Query("SELECT u FROM Unit u WHERE u.reservedByTenant.id = :tenantId AND u.status = :status")
    List<Unit> findAllByReservedByTenantIdAndStatus(@Param("tenantId") UUID tenantId, @Param("status") UnitStatus status);

    // Count summary by property & status (useful for Landlord/Agent dashboards)
    long countByPropertyIdAndStatus(UUID propertyId, UnitStatus status);

    // Auto-release expired reservations back to AVAILABLE (Story 4 scheduled job)
    @Modifying
    @Query("""
        UPDATE Unit u
        SET u.status = com.projectx.projectx1.dto.UnitStatus.AVAILABLE,
            u.reservedByTenant = null,
            u.reservedUntil = null,
            u.updatedAt = :now
        WHERE u.status = com.projectx.projectx1.dto.UnitStatus.RESERVED
          AND u.reservedUntil IS NOT NULL
          AND u.reservedUntil < :now
    """)
    int releaseExpiredReservations(@Param("now") Instant now);

    @Query("SELECT u FROM Unit u WHERE u.reservedByTenant.id = :tenantId ORDER BY u.updatedAt DESC")
    Optional<Unit> findFirstByReservedByTenantIdOrderByUpdatedAtDesc(@Param("tenantId") UUID tenantId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(value = "SELECT * FROM units WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<Unit> findByIdForUpdate(@Param("id") UUID id);
}