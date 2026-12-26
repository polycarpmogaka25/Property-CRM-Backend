package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.ReconciliationCase;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting ReconciliationCase entities.
 */
public interface ReconciliationCaseRepository extends JpaRepository<ReconciliationCase, UUID> {
    List<ReconciliationCase> findByStatusOrderByDueAtAsc(String status);
}