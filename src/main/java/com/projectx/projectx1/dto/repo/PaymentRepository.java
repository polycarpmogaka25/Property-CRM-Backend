package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.PaymentStatus;
import com.projectx.projectx1.dto.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, UUID> {

    boolean existsByTransactionReferenceIgnoreCase(String transactionReference);

    Optional<Payment> findByTransactionReference(String transactionReference);

    @Query("""
        SELECT p FROM Payment p
        JOIN FETCH p.unit u
        JOIN FETCH u.property prop
        JOIN FETCH p.tenant
        WHERE p.tenant.id = :userId
           OR prop.agent.id = :userId
           OR prop.landlord.id = :userId
        ORDER BY p.createdAt DESC
    """)
    List<Payment> findAllVisibleToUser(@Param("userId") UUID userId);

    Optional<Payment> findFirstByTenantIdAndUnitIdAndStatusOrderByPaidAtAsc(
            UUID tenantId, UUID unitId, PaymentStatus status);
}