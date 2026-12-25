package com.example.ai.rag;

import com.example.ai.chat.dto.CitationView;

import java.util.List;

/**
 * Answer for the direct RAG endpoint.
 *
 * @param matched     whether at least one knowledge chunk passed the similarity threshold
 * @param degraded    whether the LLM call failed and a fallback answer was returned
 * @param cacheHit    whether retrieval was served from the versioned search cache
 * @param threshold   similarity threshold applied
 */
public record RagResponse(
        String answer,
        List<CitationView> citations,
        boolean matched,
        boolean degraded,
        String promptVersion,
        String traceId,
        long tookMs,
        boolean cacheHit,
        int topK,
        double threshold
) {
}
