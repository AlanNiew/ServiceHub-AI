package com.example.ai.auth.dto;

public record UserView(
        Long id,
        String username,
        String displayName,
        String role,
        String phone,
        String email,
        boolean enabled
) {
}
