package com.example.ai.chat.dto;

import java.time.LocalDateTime;

public record SessionView(String sessionNo, String title, LocalDateTime lastMessageAt, LocalDateTime createdAt) {
}
