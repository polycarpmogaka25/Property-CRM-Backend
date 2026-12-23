package com.projectx.projectx1.dto.repo;

import com.projectx.projectx1.dto.entity.entity.WorkOrder;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface WorkOrderRepository extends JpaRepository<WorkOrder, UUID> {
}