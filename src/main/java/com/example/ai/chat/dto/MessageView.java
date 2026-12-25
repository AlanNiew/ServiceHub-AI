package com.example.ai.chat.dto;

import java.time.LocalDateTime;
import java.util.List;

public record MessageView(
        Long id,
        String role,
        String content,
        String intent,
        List<CitationView> citations,
        List<ToolTraceView> tools,
        boolean degraded,
        String promptVersion,
        LocalDateTime createdAt) {
}
