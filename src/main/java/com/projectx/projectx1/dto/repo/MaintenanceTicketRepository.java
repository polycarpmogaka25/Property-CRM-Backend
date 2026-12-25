package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.MaintenanceTicket;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.UUID;

public interface MaintenanceTicketRepository extends JpaRepository<MaintenanceTicket, UUID> {
    boolean existsByAssignedToAndStatusIn(UUID assignedTo, Collection<String> statuses);

    boolean existsByPropertyIdAndStatusIn(UUID propertyId, Collection<String> statuses);
}