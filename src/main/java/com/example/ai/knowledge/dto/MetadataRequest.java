package com.example.ai.knowledge.dto;

import java.time.LocalDate;

public record MetadataRequest(String title, String version, LocalDate effectiveAt, LocalDate expiresAt, String docType) {
}
