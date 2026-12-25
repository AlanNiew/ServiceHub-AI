package com.example.ai.monitor;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiCallLog {
    private Long id;
    private String traceId;
    private Long userId;
    private String scene;
    private String provider;
    private String model;
    private String promptVersion;
    private Integer promptTokens;
    private Integer completionTokens;
    private Integer totalTokens;
    private Long durationMs;
    private String status;
    private String errorMessage;
    private LocalDateTime createdAt;
}
