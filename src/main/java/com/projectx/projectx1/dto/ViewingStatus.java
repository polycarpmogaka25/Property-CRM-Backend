package com.projectx.projectx1.dto;

import com.fasterxml.jackson.annotation.JsonCreator;

/**
 * Enumerates the scheduling and outcome states of a viewing appointment.
 */
public enum ViewingStatus {
    PENDING,
    CONFIRMED,
    RESCHEDULED,
    COMPLETED,
    CANCELLED,
    DECLINED,
    EXPIRED,
    HOST_NO_SHOW,
    TENANT_NO_SHOW;

    @JsonCreator
    public static ViewingStatus fromApi(String raw) {
        if (raw == null) return null;
        String upper = raw.trim().toUpperCase();
        return "REQUESTED".equals(upper) ? PENDING : ViewingStatus.valueOf(upper);
    }

    public boolean isTerminal() {
        return switch (this) {
            case COMPLETED, CANCELLED, DECLINED, EXPIRED, HOST_NO_SHOW, TENANT_NO_SHOW -> true;
            default -> false;
        };
    }
}