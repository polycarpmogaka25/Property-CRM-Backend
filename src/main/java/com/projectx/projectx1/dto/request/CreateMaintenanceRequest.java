package com.projectx.projectx1.dto.request;

import com.projectx.projectx1.dto.MaintenanceCategory;
import com.projectx.projectx1.dto.MaintenancePriority;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.List;
import java.util.UUID;

/**
 * Request payload submitted by a tenant to report a maintenance issue on an occupied unit.
 */
@Schema(description = "Payload for a Tenant to submit a maintenance request for their occupied unit")
public record CreateMaintenanceRequest(

        @Schema(description = "ID of the occupied unit requiring maintenance")
        @NotNull(message = "Unit ID is required")
        UUID unitId,

        @Schema(description = "Issue category", example = "PLUMBING")
        @NotNull(message = "Category is required")
        MaintenanceCategory category,

        @Schema(description = "Urgency priority (defaults to MEDIUM if omitted)", example = "HIGH")
        MaintenancePriority priority,

        @Schema(description = "Detailed description of the issue",
                example = "Kitchen sink pipe is leaking underneath the cabinet.")
        @NotBlank(message = "Description is required")
        @Size(min = 10, max = 1000, message = "Description must be between 10 and 1000 characters")
        String description,

        @Schema(description = "Optional list of photo URLs showing the issue")
        @Size(max = 5, message = "You can attach up to 5 photo URLs")
        List<@NotBlank(message = "Photo URL cannot be blank") @Size(max = 500) String> photoUrls
) {
    public CreateMaintenanceRequest {
        if (description != null) {
            description = description.trim();
        }
        if (priority == null) {
            priority = MaintenancePriority.MEDIUM;
        }
        if (photoUrls == null) {
            photoUrls = List.of();
        }
    }
}