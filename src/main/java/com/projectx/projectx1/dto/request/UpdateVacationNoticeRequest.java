package com.projectx.projectx1.dto.request;

import com.projectx.projectx1.dto.DepositRefundStatus;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.VacationNoticeStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

@Schema(description = "Payload to update a vacation notice status, inspection notes, and deposit refund")
public record UpdateVacationNoticeRequest(

        @Schema(description = "New notice status", example = "COMPLETED")
        @NotNull(message = "Status is required")
        VacationNoticeStatus status,

        @Schema(description = "Inspection findings written by the Caretaker or Landlord")
        @Size(max = 1000, message = "Inspection notes must not exceed 1000 characters")
        String inspectionNotes,

        @Schema(description = "Deposit refund status", example = "REFUNDED")
        DepositRefundStatus depositRefundStatus,

        @Schema(description = "Actual amount refunded from the security deposit", example = "15000.00")
        @DecimalMin(value = "0.00", message = "Refund amount cannot be negative")
        @Digits(integer = 10, fraction = 2, message = "Refund amount must have at most 2 decimal places")
        BigDecimal depositRefundAmount,

        @Schema(description = "Optional target unit status upon COMPLETED (AVAILABLE or MAINTENANCE)", example = "AVAILABLE")
        UnitStatus postMoveOutUnitStatus
) {
    public UpdateVacationNoticeRequest {
        if (inspectionNotes != null) {
            inspectionNotes = inspectionNotes.trim();
        }
    }

    @AssertTrue(message = "Post move-out unit status must be AVAILABLE or MAINTENANCE")
    public boolean isPostMoveOutStatusValid() {
        return postMoveOutUnitStatus == null
                || postMoveOutUnitStatus == UnitStatus.AVAILABLE
                || postMoveOutUnitStatus == UnitStatus.MAINTENANCE;
    }
}