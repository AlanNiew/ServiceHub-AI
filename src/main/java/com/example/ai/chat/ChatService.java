package com.example.ai.chat;

import com.example.ai.agent.AgentExecutor;
import com.example.ai.agent.AgentOutcome;
import com.example.ai.agent.PendingConfirmation;
import com.example.ai.audit.AuditService;
import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.chat.dto.ChatResponse;
import com.example.ai.chat.dto.CitationView;
import com.example.ai.chat.dto.MessageView;
import com.example.ai.chat.dto.PendingActionView;
import com.example.ai.chat.dto.SessionView;
import com.example.ai.chat.dto.ToolTraceView;
import com.example.ai.common.api.PageResult;
import com.example.ai.common.config.AppProperties;
import com.example.ai.common.exception.BizException;
import com.example.ai.common.util.JsonUtils;
import com.example.ai.common.util.SensitiveMasker;
import com.fasterxml.jackson.core.type.TypeReference;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Consumer;

/**
 * Conversation orchestration: session ownership, message persistence, agent invocation.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ChatService {

    private static final String DEFAULT_TITLE = "新会话";
    private static final DateTimeFormatter NO_FMT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final ChatSessionMapper sessionMapper;
    private final ChatMessageMapper messageMapper;
    private final AgentExecutor agentExecutor;
    private final AuditService auditService;
    private final AppProperties props;

    public SessionView createSession(AuthPrincipal principal, String title) {
        LocalDateTime now = LocalDateTime.now();
        ChatSession session = new ChatSession();
        session.setSessionNo(generateSessionNo());
        session.setUserId(principal.id());
        session.setTitle(blankToDefault(title, DEFAULT_TITLE, 120));
        session.setContextJson("{}");
        session.setLastMessageAt(now);
        session.setCreatedAt(now);
        session.setUpdatedAt(now);
        sessionMapper.insert(session);
        return toView(session);
    }

    public List<SessionView> listSessions(AuthPrincipal principal) {
        List<ChatSession> sessions = sessionMapper.findByUserId(principal.id());
        List<SessionView> views = new ArrayList<>();
        if (sessions != null) {
            for (ChatSession s : sessions) {
                views.add(toView(s));
            }
        }
        return views;
    }

    public PageResult<MessageView> getMessages(AuthPrincipal principal, String sessionNo, int page, int size) {
        ChatSession session = requireOwnSession(principal, sessionNo);
        int safePage = Math.max(1, page);
        int safeSize = Math.min(100, Math.max(1, size));
        long total = messageMapper.countBySessionId(session.getId());
        List<ChatMessage> rows = messageMapper.selectPage(session.getId(), (safePage - 1) * safeSize, safeSize);
        List<MessageView> views = new ArrayList<>();
        if (rows != null) {
            for (ChatMessage m : rows) {
                views.add(toMessageView(m));
            }
        }
        return PageResult.of(views, total, safePage, safeSize);
    }

    public void deleteSession(AuthPrincipal principal, String sessionNo) {
        ChatSession session = requireOwnSession(principal, sessionNo);
        messageMapper.deleteBySessionId(session.getId());
        sessionMapper.deleteById(session.getId());
        auditService.log("CHAT_SESSION_DELETE", "chat_session", sessionNo, "删除会话及其消息", "SUCCESS");
    }

    /**
     * Runs one conversation turn. A missing/blank sessionNo creates a new session for the caller.
     */
    public ChatResponse chat(AuthPrincipal principal, String sessionNo, String message,
                             Consumer<String> deltaSink, Consumer<String> sessionReady) {
        String text = message == null ? "" : message.trim();
        if (text.isEmpty()) {
            throw BizException.badRequest("消息内容不能为空");
        }

        ChatSession session;
        boolean newSession = false;
        if (sessionNo == null || sessionNo.isBlank()) {
            LocalDateTime now = LocalDateTime.now();
            session = new ChatSession();
            session.setSessionNo(generateSessionNo());
            session.setUserId(principal.id());
            session.setTitle(DEFAULT_TITLE);
            session.setContextJson("{}");
            session.setLastMessageAt(now);
            session.setCreatedAt(now);
            session.setUpdatedAt(now);
            sessionMapper.insert(session);
            newSession = true;
        } else {
            session = requireOwnSession(principal, sessionNo.trim());
        }
        if (sessionReady != null) {
            sessionReady.accept(session.getSessionNo());
        }

        Map<String, Object> context = PendingConfirmation.parseContext(session.getContextJson());
        String lastIntent = context.get("lastIntent") instanceof String s ? s : null;
        PendingConfirmation pending = null;
        if (context.get("pending") instanceof Map<?, ?> raw) {
            Map<String, Object> pendingMap = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : raw.entrySet()) {
                if (e.getKey() != null) {
                    pendingMap.put(String.valueOf(e.getKey()), e.getValue());
                }
            }
            pending = PendingConfirmation.fromMap(pendingMap);
        }

        int maxHistory = Math.max(2, Math.min(30, props.getAi().getMaxHistoryMessages()));
        List<ChatMessage> history = messageMapper.findRecent(session.getId(), maxHistory);
        if (history == null) {
            history = List.of();
        }

        LocalDateTime now = LocalDateTime.now();
        ChatMessage userMsg = new ChatMessage();
        userMsg.setSessionId(session.getId());
        userMsg.setUserId(principal.id());
        userMsg.setRole("user");
        userMsg.setContent(text);
        userMsg.setTraceId(com.example.ai.common.trace.TraceContext.currentTraceId());
        userMsg.setPromptTokens(0);
        userMsg.setCompletionTokens(0);
        userMsg.setDegraded(false);
        userMsg.setCreatedAt(now);
        messageMapper.insert(userMsg);

        String promptVersion = props.getPrompt().getAgentVersion();
        AgentOutcome outcome;
        try {
            outcome = agentExecutor.execute(principal, session.getId(), text, lastIntent, history, pending,
                    promptVersion, deltaSink);
        } catch (RuntimeException e) {
            log.error("Agent execution failed: userId={}, sessionNo={}, type={}, error={}", principal.id(),
                    session.getSessionNo(), e.getClass().getSimpleName(), SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
            messageMapper.updateMeta(userMsg.getId(), null, com.example.ai.common.trace.TraceContext.currentTraceId());
            throw BizException.internal("AI 服务暂时不可用，请稍后重试");
        }

        String traceId = com.example.ai.common.trace.TraceContext.currentTraceId();
        messageMapper.updateMeta(userMsg.getId(), outcome.intent(), traceId);

        ChatMessage assistantMsg = new ChatMessage();
        assistantMsg.setSessionId(session.getId());
        assistantMsg.setUserId(principal.id());
        assistantMsg.setRole("assistant");
        assistantMsg.setContent(outcome.answer());
        assistantMsg.setIntent(outcome.intent());
        assistantMsg.setTraceId(traceId);
        assistantMsg.setPromptVersion(outcome.promptVersion());
        assistantMsg.setPromptTokens(outcome.promptTokens());
        assistantMsg.setCompletionTokens(outcome.completionTokens());
        assistantMsg.setCitationsJson(JsonUtils.toJson(outcome.citations() == null ? List.of() : outcome.citations()));
        assistantMsg.setToolCallsJson(JsonUtils.toJson(outcome.tools() == null ? List.of() : outcome.tools()));
        assistantMsg.setDegraded(outcome.degraded());
        assistantMsg.setCreatedAt(LocalDateTime.now());
        messageMapper.insert(assistantMsg);

        // Persist pending confirmation / cancel state in session context
        Map<String, Object> newContext = new LinkedHashMap<>();
        newContext.put("lastIntent", outcome.intent());
        PendingConfirmation nextPending = outcome.pending();
        boolean pendingCancelled = pending != null && nextPending == null && !outcome.pendingCreatedThisTurn();
        if (pendingCancelled) {
            newContext.put("pendingCancelled", true);
        }
        if (nextPending != null) {
            newContext.put("pending", nextPending.toMap());
        }
        String contextJson = JsonUtils.toJson(newContext);

        LocalDateTime finishedAt = LocalDateTime.now();
        sessionMapper.updateContext(session.getId(), contextJson, finishedAt, finishedAt);
        String title = session.getTitle();
        if (newSession || title == null || title.isBlank() || DEFAULT_TITLE.equals(title)) {
            String newTitle = buildTitle(text);
            if (newTitle != null) {
                sessionMapper.updateTitle(session.getId(), newTitle, finishedAt);
                session.setTitle(newTitle);
            }
        }
        session.setContextJson(contextJson);
        session.setLastMessageAt(finishedAt);

        PendingActionView pendingView = null;
        if (nextPending != null) {
            pendingView = new PendingActionView(nextPending.toolName(), nextPending.summary(), nextPending.args());
        }

        return new ChatResponse(
                session.getSessionNo(),
                userMsg.getId(),
                assistantMsg.getId(),
                outcome.answer(),
                outcome.intent(),
                outcome.citations() == null ? List.of() : outcome.citations(),
                outcome.tools() == null ? List.of() : outcome.tools(),
                outcome.degraded(),
                outcome.promptVersion(),
                traceId,
                pendingView
        );
    }

    private ChatSession requireOwnSession(AuthPrincipal principal, String sessionNo) {
        ChatSession session = sessionNo == null ? null : sessionMapper.findBySessionNo(sessionNo.trim());
        if (session == null || !principal.id().equals(session.getUserId())) {
            // Do not reveal whether another user's session exists
            throw BizException.notFound("会话不存在");
        }
        return session;
    }

    private static String generateSessionNo() {
        int suffix = ThreadLocalRandom.current().nextInt(1000, 10000);
        return "CS" + LocalDateTime.now().format(NO_FMT) + suffix;
    }

    private static String buildTitle(String text) {
        String singleLine = text.replaceAll("\\s+", " ").trim();
        if (singleLine.isEmpty()) {
            return null;
        }
        return singleLine.length() <= 30 ? singleLine : singleLine.substring(0, 30) + "…";
    }

    private static String blankToDefault(String value, String fallback, int maxLen) {
        if (value == null || value.isBlank()) {
            return fallback;
        }
        String v = value.trim();
        return v.length() <= maxLen ? v : v.substring(0, maxLen);
    }

    private static SessionView toView(ChatSession s) {
        return new SessionView(s.getSessionNo(), s.getTitle(), s.getLastMessageAt(), s.getCreatedAt());
    }

    private static MessageView toMessageView(ChatMessage m) {
        List<CitationView> citations = List.of();
        if (m.getCitationsJson() != null && !m.getCitationsJson().isBlank()) {
            try {
                citations = JsonUtils.fromJson(m.getCitationsJson(), new TypeReference<List<CitationView>>() {
                });
            } catch (Exception ignored) {
            }
        }
        List<ToolTraceView> tools = List.of();
        if (m.getToolCallsJson() != null && !m.getToolCallsJson().isBlank()) {
            try {
                tools = JsonUtils.fromJson(m.getToolCallsJson(), new TypeReference<List<ToolTraceView>>() {
                });
            } catch (Exception ignored) {
            }
        }
        return new MessageView(m.getId(), m.getRole(), m.getContent(), m.getIntent(), citations, tools,
                Boolean.TRUE.equals(m.getDegraded()), m.getPromptVersion(), m.getCreatedAt());
    }
}
