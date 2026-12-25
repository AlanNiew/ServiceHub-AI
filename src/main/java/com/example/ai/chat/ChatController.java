package com.example.ai.chat;

import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.common.security.SecurityUtils;
import com.example.ai.chat.dto.ChatRequest;
import com.example.ai.chat.dto.ChatResponse;
import com.example.ai.chat.dto.CreateSessionRequest;
import com.example.ai.chat.dto.MessageView;
import com.example.ai.chat.dto.SessionView;
import com.example.ai.common.api.ApiResponse;
import com.example.ai.common.api.PageResult;
import com.example.ai.common.util.JsonUtils;
import com.example.ai.common.util.SensitiveMasker;
import com.example.ai.common.trace.TraceContext;
import com.example.ai.common.ratelimit.RateLimitService;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.Map;
import java.util.concurrent.ExecutorService;

@Slf4j
@RestController
@RequestMapping("/api/chat")
public class ChatController {

    private static final long SSE_TIMEOUT_MS = 180_000L;

    private final ChatService chatService;
    private final RateLimitService rateLimitService;
    private final ExecutorService chatStreamExecutor;

    public ChatController(ChatService chatService,
                          RateLimitService rateLimitService,
                          @Qualifier("chatStreamExecutor") ExecutorService chatStreamExecutor) {
        this.chatService = chatService;
        this.rateLimitService = rateLimitService;
        this.chatStreamExecutor = chatStreamExecutor;
    }

    @PostMapping("/sessions")
    public ApiResponse<SessionView> createSession(@Valid @RequestBody(required = false) CreateSessionRequest request) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        String title = request == null ? null : request.title();
        return ApiResponse.ok(chatService.createSession(principal, title));
    }

    @GetMapping("/sessions")
    public ApiResponse<java.util.List<SessionView>> listSessions() {
        AuthPrincipal principal = SecurityUtils.currentUser();
        return ApiResponse.ok(chatService.listSessions(principal));
    }

    @GetMapping("/sessions/{sessionNo}/messages")
    public ApiResponse<PageResult<MessageView>> messages(@PathVariable String sessionNo,
                                                         @RequestParam(defaultValue = "1") int page,
                                                         @RequestParam(defaultValue = "50") int size) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        return ApiResponse.ok(chatService.getMessages(principal, sessionNo, page, size));
    }

    @DeleteMapping("/sessions/{sessionNo}")
    public ApiResponse<Void> deleteSession(@PathVariable String sessionNo) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        chatService.deleteSession(principal, sessionNo);
        return ApiResponse.ok(null);
    }

    /**
     * Synchronous chat turn. Returns the full answer after all tool calls complete.
     */
    @PostMapping
    public ApiResponse<ChatResponse> chat(@Valid @RequestBody ChatRequest request) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        rateLimitService.checkChat(principal.id());
        ChatResponse response = chatService.chat(principal, request.sessionNo(), request.message(), null, null);
        return ApiResponse.ok(response);
    }

    /**
     * Streaming chat turn (SSE). Events: session -> delta* -> done | error.
     */
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody ChatRequest request) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        // Rate limit synchronously so the caller receives a real 429 before the stream starts.
        rateLimitService.checkChat(principal.id());

        SseEmitter emitter = new SseEmitter(SSE_TIMEOUT_MS);
        Object sendLock = new Object();

        chatStreamExecutor.execute(TraceContext.wrap(() -> {
            try {
                ChatResponse response = chatService.chat(
                        principal,
                        request.sessionNo(),
                        request.message(),
                        delta -> sendEvent(emitter, sendLock, "delta", Map.of("content", delta)),
                        sessionNo -> sendEvent(emitter, sendLock, "session", Map.of("sessionNo", sessionNo))
                );
                sendEvent(emitter, sendLock, "done", response);
                emitter.complete();
            } catch (Exception e) {
                log.warn("Streaming chat failed: {}", SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
                String message = e.getMessage() == null ? "AI 服务暂时不可用，请稍后重试" : e.getMessage();
                boolean sent = sendEvent(emitter, sendLock, "error", Map.of("message", message));
                if (sent) {
                    emitter.complete();
                } else {
                    emitter.completeWithError(e);
                }
            }
        }));
        return emitter;
    }

    private static boolean sendEvent(SseEmitter emitter, Object lock, String name, Object payload) {
        synchronized (lock) {
            try {
                emitter.send(SseEmitter.event()
                        .name(name)
                        .data(JsonUtils.toJson(payload), MediaType.APPLICATION_JSON));
                return true;
            } catch (Exception e) {
                // Client disconnected or stream already closed
                return false;
            }
        }
    }
}
