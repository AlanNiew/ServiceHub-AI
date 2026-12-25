package com.example.ai.common.security;

import java.io.Serializable;

/**
 * Authenticated principal resolved from a signed JWT. Never constructed from model output or request bodies.
 */
public record AuthPrincipal(Long id, String username, String displayName, String role) implements Serializable {

    public UserRole userRole() {
        return UserRole.valueOf(role);
    }

    public boolean isAdmin() {
        return userRole() == UserRole.ADMIN;
    }

    public boolean isStaff() {
        return userRole().isStaff();
    }
}
