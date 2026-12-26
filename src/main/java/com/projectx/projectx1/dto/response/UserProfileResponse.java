package com.projectx.projectx1.dto.response;

import module java.base;
import com.projectx.projectx1.dto.UnitStatus;
import com.projectx.projectx1.dto.UserRole;

/**
 * Response projection returning the authenticated user profile details without sensitive credentials.
 */
public record UserProfileResponse(
        UUID id,
        String email,
        UserRole role,
        String fullName,
        String displayName,
        String phoneNumber,
        ReservationInfo reservation,
        ResidenceInfo residence
) {
    public record ReservationInfo(
            UUID unitId, String unitNumber, UUID propertyId, String propertyName, Instant reservedUntil
    ) {
    }

    public record ResidenceInfo(
            UUID unitId, String unitNumber, UnitStatus currentStatus,
            UUID propertyId, String propertyName,
            String agentName, String agentPhone,
            Instant moveInDate, long yearsLived
    ) {
    }
}