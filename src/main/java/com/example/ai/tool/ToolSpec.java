package com.example.ai.tool;

import java.util.Map;

/**
 * Declarative metadata of a tool: schema, permission floor and whether it mutates business state.
 */
public record ToolSpec(
        String name,
        String description,
        String category,
        String minRole,
        boolean writeOperation,
        Map<String, Object> inputSchema
) {
    public static final String ROLE_CUSTOMER = "CUSTOMER";
    public static final String ROLE_AGENT = "AGENT";
    public static final String ROLE_ADMIN = "ADMIN";
}
