package com.example.ai.rag;

import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.common.security.SecurityUtils;
import com.example.ai.common.api.ApiResponse;
import com.example.ai.common.ratelimit.RateLimitService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/rag")
@RequiredArgsConstructor
public class RagController {

    private final RagService ragService;
    private final RateLimitService rateLimitService;

    @PostMapping("/query")
    public ApiResponse<RagResponse> query(@Valid @RequestBody RagRequest request) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        rateLimitService.checkRag(principal.id());
        return ApiResponse.ok(ragService.query(principal, request.question(), request.topK(), request.baseId()));
    }
}
