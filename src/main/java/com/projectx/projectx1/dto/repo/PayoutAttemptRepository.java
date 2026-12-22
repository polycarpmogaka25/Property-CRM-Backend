package com.projectx.projectx1.dto.repo;

interface PayoutAttemptRepository extends JpaRepository<PayoutAttempt, UUID> {
    boolean existsByExecutionReference(String ref);
}