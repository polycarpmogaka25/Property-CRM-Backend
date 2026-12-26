package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.Agent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting Agent entities.
 */
public interface AgentRepository extends JpaRepository<Agent, UUID> {

    boolean existsByLicenseNumberIgnoreCase(String licenseNumber);

    boolean existsByLicenseNumberIgnoreCaseAndIdNot(String licenseNumber, UUID id);
}
