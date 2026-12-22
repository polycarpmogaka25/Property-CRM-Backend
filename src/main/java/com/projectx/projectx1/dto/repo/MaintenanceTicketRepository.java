package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.MaintenanceTicket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, UUID> {
    List<MaintenanceTicket> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}