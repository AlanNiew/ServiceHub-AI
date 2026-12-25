package com.example.ai.chat;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class ChatMessage {
    private Long id;
    private Long sessionId;
    private Long userId;
    private String role;
    private String content;
    private String intent;
    private String traceId;
    private String promptVersion;
    private Integer promptTokens;
    private Integer completionTokens;
    private String citationsJson;
    private String toolCallsJson;
    private Boolean degraded;
    private LocalDateTime createdAt;
}
