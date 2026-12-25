package com.example.ai.monitor;

import com.example.ai.common.config.AppProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

/**
 * Persists every LLM call into ai_call_log and feeds in-process metrics.
 * Logging failures never break the business flow.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiCallRecorder {

    private final AiCallLogMapper mapper;
    private final AiMetrics metrics;
    private final AppProperties props;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String traceId, Long userId, String scene, String promptVersion, int promptTokens,
                       int completionTokens, long durationMs, String status, String errorMessage) {
        String provider = props.getAi().getProvider();
        String model = "EMBEDDING".equals(scene) ? props.getEmbedding().getModel() : props.getAi().getModel();
        int pt = Math.max(promptTokens, 0);
        int ct = Math.max(completionTokens, 0);
        AiCallLog entry = new AiCallLog();
        entry.setTraceId(traceId);
        entry.setUserId(userId);
        entry.setScene(scene);
        entry.setProvider(provider);
        entry.setModel(model);
        entry.setPromptVersion(promptVersion);
        entry.setPromptTokens(pt);
        entry.setCompletionTokens(ct);
        entry.setTotalTokens(pt + ct);
        entry.setDurationMs(durationMs);
        entry.setStatus(status);
        entry.setErrorMessage(errorMessage == null ? null : truncate(errorMessage));
        entry.setCreatedAt(LocalDateTime.now());
        metrics.recordAi(scene, status, durationMs, pt, ct);
        try {
            mapper.insert(entry);
        } catch (Exception e) {
            log.debug("Failed to persist ai call log: {}", e.getMessage());
        }
    }

    private static String truncate(String text) {
        return text.length() > 480 ? text.substring(0, 480) : text;
    }
}
