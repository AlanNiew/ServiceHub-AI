package com.example.ai.agent;

import com.example.ai.chat.dto.PendingActionView;
import com.example.ai.common.util.JsonUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Persisted inside chat_session.context_json. A write tool call produced by the model is NOT executed
 * directly: it is stored here and only executed after the user explicitly confirms.
 */
public record PendingConfirmation(String toolName, Map<String, Object> args, String summary, long createdAtEpochMs) {

    public static final String TOOL_CREATE_REFUND_APPLICATION = "createRefundApplication";

    public boolean expired(long ttlMs) {
        return ttlMs > 0 && System.currentTimeMillis() - createdAtEpochMs > ttlMs;
    }

    public Map<String, Object> toMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("toolName", toolName);
        map.put("args", args == null ? Map.of() : args);
        map.put("summary", summary);
        map.put("createdAt", createdAtEpochMs);
        return map;
    }

    public PendingActionView view() {
        return new PendingActionView(toolName, summary, args == null ? Map.of() : args);
    }

    @SuppressWarnings("unchecked")
    public static PendingConfirmation fromMap(Map<String, Object> map) {
        if (map == null) {
            return null;
        }
        Object tool = map.get("toolName");
        Object args = map.get("args");
        if (tool == null || !(args instanceof Map<?, ?> argsMap)) {
            return null;
        }
        Object created = map.get("createdAt");
        long createdAt = created instanceof Number n ? n.longValue() : 0L;
        Object summary = map.get("summary");
        return new PendingConfirmation(String.valueOf(tool), (Map<String, Object>) argsMap,
                summary == null ? "" : String.valueOf(summary), createdAt);
    }

    /** Parses {"pending": {...}, "lastIntent": "..."} from chat_session.context_json. */
    @SuppressWarnings("unchecked")
    public static Map<String, Object> parseContext(String contextJson) {
        if (contextJson == null || contextJson.isBlank()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, Object> map = JsonUtils.toMap(contextJson);
            return map == null ? new LinkedHashMap<>() : map;
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }
}
