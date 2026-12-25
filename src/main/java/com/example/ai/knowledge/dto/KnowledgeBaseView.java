package com.example.ai.knowledge.dto;

import com.example.ai.knowledge.KbBase;

import java.time.LocalDateTime;

public record KnowledgeBaseView(Long id, String name, String description, Boolean enabled, LocalDateTime createdAt) {

    public static KnowledgeBaseView from(KbBase base) {
        return new KnowledgeBaseView(base.getId(), base.getName(), base.getDescription(), base.getEnabled(),
                base.getCreatedAt());
    }
}
