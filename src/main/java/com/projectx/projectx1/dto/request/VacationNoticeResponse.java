package com.projectx.projectx1.dto.request;

import com.projectx.projectx1.dto.DepositRefundStatus;
import com.projectx.projectx1.dto.VacationNoticeStatus;
import com.projectx.projectx1.dto.entity.VacationNotice;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record VacationNoticeResponse(
        UUID id,
        UUID unitId,
        String unitNumber,
        UUID propertyId,
        String propertyName,
        UUID tenantId,
        String tenantName,
        LocalDate intendedMoveOutDate,
        boolean shortNotice,
        String reason,
        VacationNoticeStatus status,
        String inspectionNotes,
        DepositRefundStatus depositRefundStatus,
        BigDecimal depositRefundAmount,
        Instant createdAt,
        Instant updatedAt
) {
    public static VacationNoticeResponse from(VacationNotice vn) {
        var unit = vn.getUnit();
        var property = unit.getProperty();
        return new VacationNoticeResponse(
                vn.getId(),
                unit.getId(),
                unit.getUnitNumber(),
                property.getId(),
                property.getName(),
                vn.getTenant().getId(),
                vn.getTenant().getFullName(),
                vn.getIntendedMoveOutDate(),
                vn.isShortNotice(),
                vn.getReason(),
                vn.getStatus(),
                vn.getInspectionNotes(),
                vn.getDepositRefundStatus(),
                vn.getDepositRefundAmount(),
                vn.getCreatedAt(),
                vn.getUpdatedAt()
        );
    }
}