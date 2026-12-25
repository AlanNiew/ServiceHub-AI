package com.example.ai.tool;

import com.example.ai.chat.ChatToolCallLog;
import com.example.ai.chat.ChatToolCallLogMapper;
import com.example.ai.common.util.JsonUtils;
import com.example.ai.common.util.SensitiveMasker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.Map;

/**
 * Persists a non-sensitive digest row for every tool invocation into chat_tool_call_log.
 */
@org.springframework.stereotype.Service
public class ToolCallLogService {

    private static final Logger log = LoggerFactory.getLogger(ToolCallLogService.class);

    private final ChatToolCallLogMapper mapper;

    public ToolCallLogService(ChatToolCallLogMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * @return generated row id, or {@code null} when persistence failed (tool execution must not fail because of logging)
     */
    public Long record(ToolCallContext ctx, String toolName, Map<String, Object> args, ToolResult result, String traceId) {
        try {
            ChatToolCallLog row = new ChatToolCallLog();
            row.setTraceId(traceId);
            row.setSessionId(ctx == null ? null : ctx.sessionId());
            row.setUserId(ctx == null ? null : ctx.userId());
            row.setToolName(toolName);
            row.setArgsDigest(digest(args));
            row.setResultDigest(result == null ? null : digest(result.data()));
            row.setSuccess(result != null && result.success());
            row.setDurationMs(result == null ? 0L : result.durationMs());
            row.setErrorMessage(result != null && result.errorMessage() != null
                    ? SensitiveMasker.maskAndTruncate(result.errorMessage(), 500) : null);
            row.setCreatedAt(LocalDateTime.now());
            mapper.insert(row);
            return row.getId();
        } catch (Exception e) {
            log.warn("Failed to persist tool call log: tool={}, error={}", toolName,
                    SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
            return null;
        }
    }

    public void bindMessage(Long logId, Long messageId) {
        if (logId == null || messageId == null) {
            return;
        }
        try {
            mapper.updateMessageId(logId, messageId);
        } catch (Exception e) {
            log.warn("Failed to bind tool log {} to message {}: {}", logId, messageId,
                    SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
        }
    }

    static String digest(Object value) {
        try {
            String json = value == null ? "null" : JsonUtils.toJson(value);
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(json.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash, 0, 16);
        } catch (Exception e) {
            return "unavailable";
        }
    }

}
