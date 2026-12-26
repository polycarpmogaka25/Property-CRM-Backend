package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.PaymentStatus;
import com.projectx.projectx1.dto.entity.entity.PaymentAttempt;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting PaymentAttempt entities.
 */
public interface PaymentAttemptRepository extends JpaRepository<PaymentAttempt, UUID> {
    Optional<PaymentAttempt> findByIdempotencyKey(String key);

    Optional<PaymentAttempt> findByMpesaReceiptNumber(String receipt);

    List<PaymentAttempt> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);

    List<PaymentAttempt> findByStatusAndCreatedAtBefore(String status, Instant cutoff);

    boolean existsByUnitIdAndTenantIdAndStatusIn(UUID unitId, UUID tenantId, Collection<String> statuses);

    @Query("""
            SELECT COALESCE(SUM(p.amountMinor), 0)
            FROM PaymentAttempt p
            WHERE p.unitId = :unitId AND p.tenantId = :tenantId
              AND p.purpose = :purpose AND p.status = 'COMPLETED'
            """)
    Long sumClearedByUnitTenantAndPurpose(@Param("unitId") UUID unitId,
                                          @Param("tenantId") UUID tenantId,
                                          @Param("purpose") String purpose);

    @Query(value = "SELECT * FROM payment_attempts WHERE checkout_request_id = :cid FOR UPDATE", nativeQuery = true)
    Optional<PaymentAttempt> findByCheckoutRequestIdForUpdate(@Param("cid") String checkoutRequestId);

    Optional<PaymentAttempt> findFirstByTenantIdAndUnitIdAndStatusOrderByIdDesc(UUID id, UUID id1, PaymentStatus paymentStatus);
}