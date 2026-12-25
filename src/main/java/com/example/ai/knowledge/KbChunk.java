package com.example.ai.knowledge;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class KbChunk {
    private Long id;
    private Long documentId;
    private Integer chunkIndex;
    private String section;
    private String content;
    private Integer charCount;
    private String vectorId;
    private LocalDateTime createdAt;
}
