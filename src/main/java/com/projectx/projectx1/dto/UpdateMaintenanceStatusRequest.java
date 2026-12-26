package com.projectx.projectx1.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Request payload for updating a maintenance request status and optional resolution notes.
 */
@Schema(description = "Payload for staff or landlords to update a maintenance request's status and add resolution notes")
public record UpdateMaintenanceStatusRequest(

        @NotNull(message = "Maintenance status is required")
        @Schema(description = "New status for the maintenance request", example = "IN_PROGRESS")
        MaintenanceStatus status,

        @Size(max = 1000, message = "Resolution notes must not exceed 1000 characters")
        @Schema(description = "Optional notes detailing the inspection, repair, or closure", example = "Replaced the leaking kitchen sink valve.")
        String resolutionNotes
) {
}