package com.projectx.projectx1.dto;

/**
 * Defines the application user roles and maps them to Spring Security authority strings.
 */
public enum UserRole {
    ADMIN,
    AGENT,
    LANDLORD,
    CARETAKER,
    TENANT;

    public String asAuthority() {
        return "ROLE_" + name();
    }
}

