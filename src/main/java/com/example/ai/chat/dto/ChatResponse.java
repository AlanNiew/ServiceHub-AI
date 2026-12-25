package com.example.ai.chat.dto;

import java.util.List;

/**
 * Result of one chat round (user message + assistant reply).
 */
public record ChatResponse(
        String sessionNo,
        Long userMessageId,
        Long assistantMessageId,
        String answer,
        String intent,
        List<CitationView> citations,
        List<ToolTraceView> tools,
        boolean degraded,
        String promptVersion,
        String traceId,
        PendingActionView pendingAction) {
}
