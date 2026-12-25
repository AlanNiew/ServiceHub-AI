package com.example.ai.knowledge.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateKnowledgeBaseRequest(
        @NotBlank(message = "知识库名称不能为空")
        @Size(max = 64, message = "知识库名称不能超过 64 个字符")
        String name,
        @Size(max = 255, message = "知识库描述不能超过 255 个字符")
        String description
) {
}
