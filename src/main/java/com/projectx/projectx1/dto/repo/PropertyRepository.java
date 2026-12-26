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

/**
 * Spring Data JPA repository for querying and persisting Property entities.
 */
@Repository
public interface PropertyRepository extends JpaRepository<Property, UUID> {

    Optional<Property> findByPropertyCodeIgnoreCase(String propertyCode);

    boolean existsByPropertyCodeIgnoreCase(String propertyCode);

    Optional<Property> findFirstByCaretakerId(UUID caretakerId);

    List<Property> findAllByCaretakerId(UUID caretakerId);

    boolean existsByAgentIdAndListedTrue(UUID agentId);

    boolean existsByCaretakerIdAndListedTrue(UUID caretakerId);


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