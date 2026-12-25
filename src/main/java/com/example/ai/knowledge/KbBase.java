package com.example.ai.knowledge;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class KbBase {
    private Long id;
    private String name;
    private String description;
    private Boolean enabled;
    private LocalDateTime createdAt;
}
