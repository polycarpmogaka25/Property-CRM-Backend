package com.projectx.projectx1.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.UUID;

/**
 * Request payload for booking a property or unit viewing appointment.
 */
@Schema(description = "Payload for a Tenant to request a property or unit viewing")
public record CreateViewingRequest(

        @Schema(description = "ID of the property to view")
        @NotNull(message = "Property ID is required")
        UUID propertyId,

        @Schema(description = "Optional: specific unit ID to view")
        UUID unitId,

        @Schema(description = "Preferred viewing date and time in UTC (must be in the future)",
                example = "2026-12-25T10:00:00Z")
        @NotNull(message = "Scheduled date and time is required")
        @Future(message = "Viewing date and time must be in the future")
        Instant scheduledAt,

        @Schema(description = "Optional notes or questions for the Agent/Caretaker",
                example = "I would like to check parking availability as well.")
        @Size(max = 500, message = "Notes must not exceed 500 characters")
        String notes
) {
    public CreateViewingRequest {
        if (notes != null) {
            notes = notes.trim();
        }
    }
}