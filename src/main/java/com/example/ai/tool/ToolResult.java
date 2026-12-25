package com.example.ai.tool;

import com.example.ai.common.util.JsonUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Uniform tool result. {@link #envelopeJson()} is the JSON string the LLM sees as the tool response,
 * shaped as {"success":bool,"data":{...},"error":null|"message"}.
 */
public record ToolResult(boolean success, Map<String, Object> data, String errorCode, String errorMessage, long durationMs) {

    public static ToolResult ok(Map<String, Object> data, long durationMs) {
        return new ToolResult(true, data == null ? Map.of() : data, null, null, durationMs);
    }

    public static ToolResult failure(String errorCode, String errorMessage, long durationMs) {
        return new ToolResult(false, Map.of(), errorCode, errorMessage, durationMs);
    }

    public String envelopeJson() {
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("success", success);
        envelope.put("data", data == null ? Map.of() : data);
        envelope.put("error", success ? null : errorMessage);
        return JsonUtils.toJson(envelope);
    }
}
