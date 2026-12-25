package com.example.ai.knowledge.dto;

public record SearchHitView(Long documentId, String title, String section, String version, String effectiveAt,
                           Double score, String content) {
}
