package com.projectx.projectx1.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Future;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.UUID;

@Schema(description = "Payload for a Tenant to submit a move-out (vacation) notice")
public record CreateVacationNoticeRequest(

        @Schema(description = "ID of the occupied unit being vacated")
        @NotNull(message = "Unit ID is required")
        UUID unitId,

        @Schema(description = "Intended move-out date (must be in the future)", example = "2027-02-01")
        @NotNull(message = "Intended move-out date is required")
        @Future(message = "Intended move-out date must be in the future")
        LocalDate intendedMoveOutDate,

        @Schema(description = "Optional reason for moving out", example = "Relocating for work")
        @Size(max = 500, message = "Reason must not exceed 500 characters")
        String reason
) {
    public CreateVacationNoticeRequest {
        if (reason != null) {
            reason = reason.trim();
        }
    }
}