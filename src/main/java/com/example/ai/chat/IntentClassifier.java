package com.example.ai.chat;

import com.example.ai.chat.llm.local.LocalChatModel;
import com.example.ai.common.trace.TraceContext;
import com.example.ai.common.util.SensitiveMasker;
import com.example.ai.monitor.AiCallRecorder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.converter.BeanOutputConverter;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Structured intent classification: asks the model for JSON and validates it into {@link IntentResult};
 * any model/parse failure falls back to deterministic rules.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IntentClassifier {

    private final PromptService promptService;
    private final LlmInvoker llmInvoker;
    private final AiCallRecorder recorder;

    private final BeanOutputConverter<IntentResult> converter = new BeanOutputConverter<>(IntentResult.class);

    public IntentResult classify(String message, String lastIntent, Long userId) {
        String traceId = TraceContext.currentTraceId();
        long start = System.currentTimeMillis();
        try {
            String system = LocalChatModel.STRUCTURED_MARKER + "\n" + promptService.intentTemplate()
                    + "\n[LAST_INTENT]" + (lastIntent == null ? "" : lastIntent) + "[/LAST_INTENT]\n"
                    + "请严格按以下 JSON Schema 输出：\n" + converter.getFormat();
            Prompt prompt = new Prompt(List.of(new SystemMessage(system), new UserMessage(message)));
            ChatResponse response = llmInvoker.call(prompt);
            String raw = response.getResult().getOutput().getText();
            IntentResult parsed = converter.convert(raw);
            if (parsed == null) {
                throw new IllegalStateException("意图解析结果为空");
            }
            IntentResult result = new IntentResult(parsed.normalizedIntent(),
                    parsed.confidence() > 0 ? parsed.confidence() : 0.8,
                    parsed.reason() == null ? "model" : parsed.reason());
            recorder.record(traceId, userId, "INTENT", null, LlmInvoker.promptTokens(response),
                    LlmInvoker.completionTokens(response), System.currentTimeMillis() - start, "SUCCESS", null);
            return result;
        } catch (Exception e) {
            log.warn("Intent classification fell back to rules: {}", SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
            recorder.record(traceId, userId, "INTENT", null, 0, 0, System.currentTimeMillis() - start, "DEGRADED", e.getMessage());
            return IntentHeuristics.classify(message, lastIntent);
        }
    }
}
