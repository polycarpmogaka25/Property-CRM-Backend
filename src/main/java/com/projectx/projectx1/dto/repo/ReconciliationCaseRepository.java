package com.projectx.projectx1.dto.repo;

public interface ReconciliationCaseRepository extends JpaRepository<ReconciliationCase, UUID> {
    List<ReconciliationCase> findByStatusOrderByDueAtAsc(String status);
}