package com.example.ai.chat.dto;

import jakarta.validation.constraints.Size;

public record CreateSessionRequest(@Size(max = 120, message = "会话标题不能超过 120 字") String title) {
}
