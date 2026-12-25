package com.example.ai.tool;

import com.example.ai.common.util.SensitiveMasker;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Non-sensitive summary of one executed tool call, persisted with the assistant message.
 */
public record ToolTrace(Long logId, String toolName, Map<String, Object> argsSummary, boolean success,
                        String errorCode, String errorMessage, long durationMs, Map<String, Object> data) {

    public static ToolTrace of(Long logId, String toolName, Map<String, Object> args, ToolResult result) {
        Map<String, Object> safeArgs = new LinkedHashMap<>();
        if (args != null) {
            args.forEach((k, v) -> safeArgs.put(k, v instanceof String s
                    ? SensitiveMasker.maskAndTruncate(s, 120) : v));
        }
        return new ToolTrace(logId, toolName, safeArgs, result.success(), result.errorCode(), result.errorMessage(),
                result.durationMs(), result.data());
    }

    public Map<String, Object> toSummaryMap() {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("toolName", toolName);
        map.put("args", argsSummary);
        map.put("success", success);
        if (errorCode != null) {
            map.put("errorCode", errorCode);
        }
        if (errorMessage != null) {
            map.put("errorMessage", errorMessage);
        }
        map.put("durationMs", durationMs);
        return map;
    }
}
