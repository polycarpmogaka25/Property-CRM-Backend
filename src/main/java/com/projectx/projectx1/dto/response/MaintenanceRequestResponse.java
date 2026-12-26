package com.projectx.projectx1.dto.response;

import com.projectx.projectx1.dto.MaintenanceCategory;
import com.projectx.projectx1.dto.MaintenancePriority;
import com.projectx.projectx1.dto.MaintenanceStatus;
import com.projectx.projectx1.dto.entity.MaintenanceRequest;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Response projection returning maintenance request details including unit, tenant, and assignee information.
 */
public record MaintenanceRequestResponse(
        UUID id,
        UUID unitId,
        String unitNumber,
        UUID propertyId,
        String propertyName,
        UUID tenantId,
        String tenantName,
        UUID assignedToId,
        String assignedToName,
        MaintenanceCategory category,
        MaintenancePriority priority,
        MaintenanceStatus status,
        String description,
        List<String> photoUrls,
        String resolutionNotes,
        Instant resolvedAt,
        Instant createdAt,
        Instant updatedAt
) {
    public static MaintenanceRequestResponse from(MaintenanceRequest m) {
        var unit = m.getUnit();
        var property = unit.getProperty();
        return new MaintenanceRequestResponse(
                m.getId(),
                unit.getId(),
                unit.getUnitNumber(),
                property.getId(),
                property.getName(),
                m.getTenant().getId(),
                m.getTenant().getFullName(),
                m.getAssignedTo() != null ? m.getAssignedTo().getId() : null,
                m.getAssignedTo() != null ? m.getAssignedTo().getFullName() : null,
                m.getCategory(),
                m.getPriority(),
                m.getStatus(),
                m.getDescription(),
                m.getPhotoUrls(),
                m.getResolutionNotes(),
                m.getResolvedAt(),
                m.getCreatedAt(),
                m.getUpdatedAt()
        );
    }
}