package com.projectx.projectx1.dto.repo;


import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UnitType;
import com.projectx.projectx1.dto.entity.Property;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PropertyRepository extends JpaRepository<Property, UUID> {

    Optional<Property> findByPropertyCodeIgnoreCase(String propertyCode);

    boolean existsByPropertyCodeIgnoreCase(String propertyCode);

    // Public listing browse (Story 3)
    List<Property> findAllByListedTrueOrderByCreatedAtDesc();

    // Landlord-owned properties (Story 1)
    List<Property> findAllByLandlordIdOrderByCreatedAtDesc(UUID landlordId);

    // Staff-assigned properties (Story 2)
    List<Property> findAllByAgentId(UUID agentId);

    List<Property> findAllByCaretakerId(UUID caretakerId);

    // Role-scoped list: Landlord, assigned Agent, or assigned Caretaker
    @Query("""
        SELECT p FROM Property p
        WHERE p.landlord.id = :userId
           OR p.agent.id = :userId
           OR p.caretaker.id = :userId
        ORDER BY p.createdAt DESC
    """)
    List<Property> findAllAccessibleByUser(@Param("userId") UUID userId);

    // Browse & filter listed properties by location, unit type, and rent range (Story 3)
    @Query("""
        SELECT DISTINCT p FROM Property p
        JOIN p.units u
        WHERE p.listed = true
          AND (:location IS NULL OR LOWER(p.location) LIKE LOWER(CONCAT('%', :location, '%')))
          AND (:unitType IS NULL OR u.unitType = :unitType)
          AND (:maxRent IS NULL OR u.monthlyRent <= :maxRent)
          AND (:status IS NULL OR u.status = :status)
        ORDER BY p.createdAt DESC
    """)
    List<Property> searchListedProperties(
            @Param("location") String location,
            @Param("unitType") UnitType unitType,
            @Param("maxRent") BigDecimal maxRent,
            @Param("status") UnitStatus status
    );
}