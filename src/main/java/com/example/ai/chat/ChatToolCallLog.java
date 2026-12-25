package com.example.ai.chat;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ChatToolCallLog {
    private Long id;
    private String traceId;
    private Long sessionId;
    private Long messageId;
    private Long userId;
    private String toolName;
    private String argsDigest;
    private String resultDigest;
    private Boolean success;
    private Long durationMs;
    private String errorMessage;
    private LocalDateTime createdAt;
}
