package com.example.ai.auth.dto;

public record LoginResponse(
        String token,
        String tokenType,
        long expiresInSeconds,
        UserView user
) {
}
