package com.projectx.projectx1.dto.repo;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ReconciliationCaseRepository extends JpaRepository<ReconciliationCase, UUID> {
    List<ReconciliationCase> findByStatusOrderByDueAtAsc(String status);
}