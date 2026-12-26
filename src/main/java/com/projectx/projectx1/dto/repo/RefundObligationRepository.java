package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.RefundObligation;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting RefundObligation entities.
 */
public interface RefundObligationRepository extends JpaRepository<RefundObligation, UUID> {
}