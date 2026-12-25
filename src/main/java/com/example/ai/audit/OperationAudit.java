package com.example.ai.audit;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OperationAudit {
    private Long id;
    private String traceId;
    private Long userId;
    private String username;
    private String role;
    private String action;
    private String resourceType;
    private String resourceId;
    private String detail;
    private String result;
    private String ip;
    private LocalDateTime createdAt;
}
