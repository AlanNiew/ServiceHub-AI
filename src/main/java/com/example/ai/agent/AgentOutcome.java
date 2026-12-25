package com.example.ai.agent;

import com.example.ai.chat.dto.CitationView;
import com.example.ai.chat.dto.ToolTraceView;

import java.util.List;

/**
 * Result of running the agent (LLM + tools + confirmation gate) for one user message.
 */
public record AgentOutcome(
        String answer,
        String intent,
        List<CitationView> citations,
        List<ToolTraceView> tools,
        boolean degraded,
        String promptVersion,
        int promptTokens,
        int completionTokens,
        PendingConfirmation pending,
        boolean pendingCreatedThisTurn) {
}
