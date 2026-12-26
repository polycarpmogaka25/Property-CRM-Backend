package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.PayoutAttempt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting PayoutAttempt entities.
 */
public interface PayoutAttemptRepository extends JpaRepository<PayoutAttempt, UUID> {
    boolean existsByExecutionReference(String ref);
}