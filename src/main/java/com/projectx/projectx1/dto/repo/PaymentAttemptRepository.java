package com.projectx.projectx1.dto.repo;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PaymentAttemptRepository extends JpaRepository<PaymentAttempt, UUID> {
    Optional<PaymentAttempt> findByIdempotencyKey(String key);
    Optional<PaymentAttempt> findByMpesaReceiptNumber(String receipt);
    List<PaymentAttempt> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
    List<PaymentAttempt> findByStatusAndCreatedAtBefore(String status, Instant cutoff);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from PaymentAttempt p where p.checkoutRequestId = :cid")
    Optional<PaymentAttempt> findByCheckoutRequestIdForUpdate(@Param("cid") String checkoutRequestId);
}