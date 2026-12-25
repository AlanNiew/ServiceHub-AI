package com.example.ai.knowledge.dto;

import java.util.List;

public record SearchResponse(String query, int topK, double scoreThreshold, String vectorBackend, int hitCount,
                             long tookMs, boolean cacheHit, List<SearchHitView> hits) {
}
