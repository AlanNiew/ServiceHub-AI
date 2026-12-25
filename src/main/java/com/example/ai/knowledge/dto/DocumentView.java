package com.example.ai.knowledge.dto;

import com.example.ai.knowledge.KbDocument;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record DocumentView(Long id, Long baseId, String title, String filename, String fileType, Long fileSize,
                           String status, Boolean enabled, Integer chunkCount, String errorMessage, String version,
                           LocalDate effectiveAt, LocalDate expiresAt, String docType, LocalDateTime createdAt,
                           LocalDateTime updatedAt) {

    public static DocumentView from(KbDocument d) {
        return new DocumentView(d.getId(), d.getBaseId(), d.getTitle(), d.getFilename(), d.getFileType(), d.getFileSize(),
                d.getStatus(), d.getEnabled(), d.getChunkCount(), d.getErrorMessage(), d.getVersion(), d.getEffectiveAt(),
                d.getExpiresAt(), d.getDocType(), d.getCreatedAt(), d.getUpdatedAt());
    }
}
