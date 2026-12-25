package com.example.ai.knowledge.dto;

import com.example.ai.knowledge.KbChunk;

public record ChunkView(Long id, Integer chunkIndex, String section, String content, Integer charCount, String vectorId) {

    public static ChunkView from(KbChunk c) {
        return new ChunkView(c.getId(), c.getChunkIndex(), c.getSection(), c.getContent(), c.getCharCount(), c.getVectorId());
    }
}
