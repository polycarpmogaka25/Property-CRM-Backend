package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.MaintenanceTicket;

interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, UUID> {
    List<MaintenanceTicket> findByTenantIdOrderByCreatedAtDesc(UUID tenantId);
}