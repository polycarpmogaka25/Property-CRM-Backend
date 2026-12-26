package com.projectx.projectx1.dto;

/**
 * Enumerates the availability and occupancy states of a rentable unit.
 */
public enum UnitStatus {
    AVAILABLE,
    RESERVED,   // Pending deposit + initial rent payment (Story 3)
    OCCUPIED,   // Payment confirmed (Story 4)
    MAINTENANCE
}
