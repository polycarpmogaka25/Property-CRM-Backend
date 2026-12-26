package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.Receipt;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository for querying and persisting Receipt entities.
 */
public interface ReceiptRepository extends JpaRepository<Receipt, UUID> {

    Optional<Receipt> findByPaymentAttemptId(UUID paymentAttemptId);

    Optional<Receipt> findByReceiptNumber(String receiptNumber);

    Optional<Receipt> findByMpesaReceiptNumber(String mpesaReceiptNumber);

    List<Receipt> findByTenantIdOrderByIssuedAtDesc(UUID tenantId);

    List<Receipt> findAllByOrderByIssuedAtDesc();
}
