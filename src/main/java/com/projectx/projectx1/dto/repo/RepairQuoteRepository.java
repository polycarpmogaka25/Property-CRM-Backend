package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.RepairQuote;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting RepairQuote entities.
 */
public interface RepairQuoteRepository extends JpaRepository<RepairQuote, UUID> {
}