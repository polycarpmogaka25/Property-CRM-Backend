package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.DepositSettlement;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

import com.projectx.projectx1.dto.entity.entity.DepositSettlement;

public interface DepositSettlementRepository extends JpaRepository<DepositSettlement, UUID> {}
