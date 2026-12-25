package com.example.ai.common.security;

/**
 * System roles. CUSTOMER is the only self-registerable role.
 */
public enum UserRole {
    CUSTOMER,
    AGENT,
    ADMIN;

    public boolean isStaff() {
        return this == AGENT || this == ADMIN;
    }
}
