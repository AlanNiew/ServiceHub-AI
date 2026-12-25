package com.example.ai.chat.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record ChatRequest(
        @Size(max = 64, message = "sessionNo 过长") String sessionNo,
        @NotBlank(message = "消息内容不能为空") @Size(max = 2000, message = "消息内容不能超过 2000 字") String message) {
}
