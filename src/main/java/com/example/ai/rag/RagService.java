package com.example.ai.rag;

import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.chat.PromptService;
import com.example.ai.chat.dto.CitationView;
import com.example.ai.common.config.AppProperties;
import com.example.ai.common.exception.BizException;
import com.example.ai.common.trace.TraceContext;
import com.example.ai.common.util.PromptGuard;
import com.example.ai.common.util.SensitiveMasker;
import com.example.ai.chat.LlmInvoker;
import com.example.ai.knowledge.KnowledgeSearchService;
import com.example.ai.monitor.AiCallRecorder;
import com.example.ai.vectorstore.VectorHit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Direct RAG question answering: retrieve -> threshold gate -> prompt -> grounded answer with citations.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RagService {

    public static final String NO_ANSWER = "根据现有知识库无法确认该问题的答案，建议联系人工客服获取准确信息。";
    public static final String DEGRADED_ANSWER = "抱歉，AI 服务暂时不可用，请稍后重试，或联系人工客服获取帮助。";

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(context|question)}");
    private static final String SCENE = "RAG";

    private final KnowledgeSearchService searchService;
    private final PromptService promptService;
    private final LlmInvoker llmInvoker;
    private final AiCallRecorder recorder;
    private final AppProperties props;

    public RagResponse query(AuthPrincipal principal, String question, Integer topK) {
        return query(principal, question, topK, null);
    }

    public RagResponse query(AuthPrincipal principal, String question, Integer topK, Long baseId) {
        long start = System.currentTimeMillis();
        String traceId = TraceContext.currentTraceId();
        String version = promptService.currentRagVersion();
        String q = question == null ? "" : question.trim();
        if (q.isEmpty()) {
            throw BizException.badRequest("问题不能为空");
        }

        KnowledgeSearchService.SearchOutcome outcome = searchService.searchWithMeta(q, topK, baseId);
        List<VectorHit> hits = outcome.hits() == null ? List.of() : outcome.hits();
        List<CitationView> citations = toCitations(hits);
        int max = Math.max(1, props.getRag().getMaxCitations());
        if (citations.size() > max) {
            citations = new ArrayList<>(citations.subList(0, max));
        }

        // ---- No reliable evidence above the similarity threshold
        if (hits.isEmpty()) {
            long took = System.currentTimeMillis() - start;
            safeRecord(traceId, principal.id(), version, 0, 0, took, "NO_ANSWER", null);
            return new RagResponse(NO_ANSWER, List.of(), false, false, version, traceId, took,
                    outcome.cacheHit(), outcome.topK(), outcome.threshold());
        }

        String template = promptService.ragTemplate(version);
        String context = buildContext(hits, max);
        String safeQuestion = SensitiveMasker.truncate(q, 500);
        String rendered = render(template, context, safeQuestion);

        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(rendered));
        messages.add(new UserMessage(safeQuestion));

        int promptTokens = 0;
        int completionTokens = 0;
        try {
            ChatResponse response = llmInvoker.call(new Prompt(messages, options()));
            promptTokens = LlmInvoker.promptTokens(response);
            completionTokens = LlmInvoker.completionTokens(response);
            String answer = response.getResult().getOutput().getText();
            if (!StringUtils.hasText(answer)) {
                answer = NO_ANSWER;
            }
            long took = System.currentTimeMillis() - start;
            safeRecord(traceId, principal.id(), version, promptTokens, completionTokens, took, "SUCCESS", null);
            return new RagResponse(answer.trim(), citations, true, false, version, traceId, took,
                    outcome.cacheHit(), outcome.topK(), outcome.threshold());
        } catch (Exception e) {
            String rawError = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
            String err = SensitiveMasker.maskAndTruncate(rawError, 480);
            log.warn("RAG generation degraded: {}", err);
            long took = System.currentTimeMillis() - start;
            safeRecord(traceId, principal.id(), version, promptTokens, completionTokens, took, "DEGRADED", err);
            return new RagResponse(DEGRADED_ANSWER, citations, true, true, version, traceId, took,
                    outcome.cacheHit(), outcome.topK(), outcome.threshold());
        }
    }

    private ToolCallingChatOptions options() {
        AppProperties.Ai ai = props.getAi();
        return ToolCallingChatOptions.builder()
                .toolCallbacks(List.<ToolCallback>of())
                .internalToolExecutionEnabled(false)
                .temperature(ai.getTemperature())
                .maxTokens(ai.getMaxTokens())
                .build();
    }

    private static List<CitationView> toCitations(List<VectorHit> hits) {
        List<CitationView> citations = new ArrayList<>();
        int index = 1;
        for (VectorHit hit : hits) {
            citations.add(new CitationView(
                    index++,
                    hit.documentId(),
                    hit.chunkId(),
                    hit.metaString("title"),
                    hit.metaString("section"),
                    hit.metaString("version"),
                    hit.metaString("effectiveAt"),
                    hit.score(),
                    SensitiveMasker.truncate(hit.content(), 160)
            ));
        }
        return citations;
    }

    private static String buildContext(List<VectorHit> hits, int max) {
        StringBuilder sb = new StringBuilder();
        int used = 0;
        for (VectorHit hit : hits) {
            if (used >= max) {
                break;
            }
            used++;
            String title = safe(hit.metaString("title"), "未命名文档");
            String section = hit.metaString("section");
            String version = hit.metaString("version");
            String effectiveAt = hit.metaString("effectiveAt");
            String content = PromptGuard.sanitizeContext(SensitiveMasker.truncate(hit.content(), 1600));
            sb.append('[').append(used).append("] documentId=").append(hit.documentId())
                    .append(" | title=").append(title)
                    .append(" | section=").append(safe(section, ""))
                    .append(" | version=").append(safe(version, ""))
                    .append(" | effective=").append(safe(effectiveAt, ""))
                    .append(" | score=").append(hit.score()).append('\n');
            sb.append(content).append("\n\n");
        }
        return sb.toString().trim();
    }

    private static String render(String template, String context, String question) {
        Map<String, String> values = new LinkedHashMap<>();
        values.put("context", context == null ? "" : context);
        values.put("question", question == null ? "" : question);
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            m.appendReplacement(sb, Matcher.quoteReplacement(values.getOrDefault(m.group(1), "")));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private void safeRecord(String traceId, Long userId, String version, int pt, int ct, long took,
                            String status, String error) {
        try {
            recorder.record(traceId, userId, SCENE, version, pt, ct, took, status, error);
        } catch (Exception e) {
            log.debug("Failed to record RAG ai call: {}", SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
        }
    }

    private static String safe(String value, String fallback) {
        return StringUtils.hasText(value) ? value : fallback;
    }
}
