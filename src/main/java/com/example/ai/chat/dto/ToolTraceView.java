package com.example.ai.chat.dto;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * API-friendly view of one tool call made by the agent.
 */
public record ToolTraceView(String toolName, Map<String, Object> args, boolean success, String errorCode,
                            String errorMessage, long durationMs, String resultSummary) {

    public static ToolTraceView of(String toolName, Map<String, Object> args, boolean success,
                                   String errorCode, String errorMessage, long durationMs, String resultSummary) {
        return new ToolTraceView(toolName, args == null ? new LinkedHashMap<>() : args, success,
                errorCode, errorMessage, durationMs, resultSummary);
    }
}
