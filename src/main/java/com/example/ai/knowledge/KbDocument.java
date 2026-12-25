package com.example.ai.knowledge;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Data
public class KbDocument {
    private Long id;
    private Long baseId;
    private String title;
    private String filename;
    private String fileType;
    private Long fileSize;
    private String contentHash;
    private String status;
    private Boolean enabled;
    private Integer chunkCount;
    private String errorMessage;
    private Long uploadedBy;
    private String version;
    private LocalDate effectiveAt;
    private LocalDate expiresAt;
    private String docType;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
