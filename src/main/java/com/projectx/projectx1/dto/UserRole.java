package com.projectx.projectx1.dto;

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

