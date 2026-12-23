package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.DepositSettlement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface DepositSettlementRepository extends JpaRepository<DepositSettlement, UUID> {
}
