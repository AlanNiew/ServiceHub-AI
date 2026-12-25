package com.example.ai.rag;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RagRequest(
        @NotBlank(message = "问题不能为空")
        @Size(max = 500, message = "问题长度不能超过 500 个字符")
        String question,
        @Min(value = 1, message = "topK 最小为 1")
        @Max(value = 20, message = "topK 最大为 20")
        Integer topK,
        Long baseId
) {
}
