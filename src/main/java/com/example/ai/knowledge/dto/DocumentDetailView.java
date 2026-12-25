package com.example.ai.knowledge.dto;

import java.util.List;

public record DocumentDetailView(DocumentView document, List<ChunkView> chunks) {
}
