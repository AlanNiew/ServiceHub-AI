package com.example.ai.tool;

import com.example.ai.common.security.AuthPrincipal;

/**
 * Server-side execution context of a tool call. The identity always comes from the verified JWT
 * principal, never from model output or tool arguments.
 */
public record ToolCallContext(Long userId, String username, String displayName, String role, Long sessionId, String traceId) {

    public static ToolCallContext of(AuthPrincipal principal, Long sessionId, String traceId) {
        if (principal == null) {
            return new ToolCallContext(null, null, null, null, sessionId, traceId);
        }
        return new ToolCallContext(principal.id(), principal.username(), principal.displayName(), principal.role(),
                sessionId, traceId);
    }

    public AuthPrincipal principal() {
        return new AuthPrincipal(userId, username, displayName, role);
    }

    public boolean isAuthenticated() {
        return userId != null && role != null;
    }

    /**
     * @param minRole CUSTOMER / AGENT / ADMIN
     */
    public boolean hasRole(String minRole) {
        return roleRank(role) >= roleRank(minRole);
    }

    public static int roleRank(String role) {
        if (role == null) {
            return 0;
        }
        return switch (role.trim().toUpperCase()) {
            case "CUSTOMER" -> 1;
            case "AGENT" -> 2;
            case "ADMIN" -> 3;
            default -> 0;
        };
    }
}
