package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.Tenant;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting Tenant entities.
 */
public interface TenantRepository extends JpaRepository<Tenant, UUID> {

    Optional<Tenant> findByIdNumberIgnoreCase(String idNumber);

    boolean existsByIdNumberIgnoreCase(String idNumber);

    boolean existsByIdNumberIgnoreCaseAndIdNot(String idNumber, UUID id);
}
