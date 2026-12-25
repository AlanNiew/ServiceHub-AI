package com.example.ai.chat.dto;

/**
 * Citation candidate shown to the user: index [1..n] maps to a concrete knowledge chunk.
 */
public record CitationView(int index, Long documentId, String chunkId, String title, String section,
                           String version, String effectiveAt, double score, String snippet) {
}
