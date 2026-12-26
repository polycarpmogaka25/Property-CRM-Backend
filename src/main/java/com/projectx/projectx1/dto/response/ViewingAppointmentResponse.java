package com.projectx.projectx1.dto.response;

import com.projectx.projectx1.dto.ViewingStatus;
import com.projectx.projectx1.dto.entity.ViewingAppointment;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

/**
 * Response projection returning viewing appointment schedule, participants, and status details.
 */
@Schema(description = "Viewing appointment details returned by the API")
public record ViewingAppointmentResponse(
        UUID id,
        UUID propertyId,
        String propertyName,
        UUID unitId,
        String unitNumber,
        UUID tenantId,
        String tenantName,
        UUID hostId,
        String hostName,
        Instant scheduledAt,
        ViewingStatus status,
        UUID approvedBy,
        Instant approvedAt,
        String notes,
        Instant createdAt,
        Instant updatedAt
) {
    public static ViewingAppointmentResponse from(ViewingAppointment v) {
        return new ViewingAppointmentResponse(
                v.getId(),
                v.getProperty().getId(),
                v.getProperty().getName(),
                v.getUnit() != null ? v.getUnit().getId() : null,
                v.getUnit() != null ? v.getUnit().getUnitNumber() : null,
                v.getTenant().getId(),
                v.getTenant().getFullName(),
                v.getHost().getId(),
                v.getHost().getFullName(),
                v.getScheduledAt(),
                v.getStatus(),
                v.getApprovedBy() == null ? null : v.getApprovedBy().getId(),
                v.getApprovedAt(),
                v.getNotes(),
                v.getCreatedAt(),
                v.getUpdatedAt()
        );
    }
}