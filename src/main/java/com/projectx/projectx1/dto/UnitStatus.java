package com.projectx.projectx1.dto;

public enum UnitStatus {
    AVAILABLE,
    RESERVED,   // Pending deposit + initial rent payment (Story 3)
    OCCUPIED,   // Payment confirmed (Story 4)
    MAINTENANCE
}
