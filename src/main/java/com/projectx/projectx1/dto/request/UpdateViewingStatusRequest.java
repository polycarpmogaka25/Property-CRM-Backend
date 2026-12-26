package com.projectx.projectx1.dto.request;

import com.projectx.projectx1.dto.ViewingStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/**
 * Request payload for confirming, rescheduling, cancelling, or closing a viewing appointment.
 */
@Schema(description = "Payload to confirm, reschedule, complete, or cancel a viewing appointment")
public record UpdateViewingStatusRequest(

        @Schema(description = "New status for the viewing", example = "CONFIRMED")
        @NotNull(message = "Status is required")
        ViewingStatus status,

        @Schema(description = "Required when status is RESCHEDULED (must be in the future)",
                example = "2026-12-26T14:00:00Z")
        Instant rescheduledAt,

        @Schema(description = "Optional notes or reason for reschedule/cancellation",
                example = "Confirmed. Meet at the main gate.")
        @Size(max = 500, message = "Notes must not exceed 500 characters")
        String notes
) {
    public UpdateViewingStatusRequest {
        if (notes != null) {
            notes = notes.trim();
        }
    }

    @AssertTrue(message = "A future rescheduledAt timestamp is required when rescheduling a viewing")
    public boolean isRescheduleDateValid() {
        if (status != ViewingStatus.RESCHEDULED) {
            return true;
        }
        return rescheduledAt != null && rescheduledAt.isAfter(Instant.now());
    }
}