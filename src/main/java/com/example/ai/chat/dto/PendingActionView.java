package com.example.ai.chat.dto;

import java.util.Map;

/**
 * A write operation that waits for explicit user confirmation.
 */
public record PendingActionView(String toolName, String summary, Map<String, Object> args) {
}
