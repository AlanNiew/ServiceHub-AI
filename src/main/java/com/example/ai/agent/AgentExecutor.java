package com.example.ai.agent;

import com.example.ai.chat.ChatMessage;
import com.example.ai.chat.IntentHeuristics;
import com.example.ai.chat.IntentResult;
import com.example.ai.chat.IntentClassifier;
import com.example.ai.chat.LlmInvoker;
import com.example.ai.chat.PromptService;
import com.example.ai.chat.dto.CitationView;
import com.example.ai.chat.dto.ToolTraceView;
import com.example.ai.chat.llm.local.LocalChatModel;
import com.example.ai.common.config.AppProperties;
import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.common.trace.TraceContext;
import com.example.ai.common.util.JsonUtils;
import com.example.ai.common.util.PromptGuard;
import com.example.ai.common.util.SensitiveMasker;
import com.example.ai.monitor.AiCallRecorder;
import com.example.ai.monitor.AiMetrics;
import com.example.ai.tool.BusinessToolCallback;
import com.example.ai.tool.BusinessToolExecutor;
import com.example.ai.tool.ToolArgsValidator;
import com.example.ai.tool.ToolCallContext;
import com.example.ai.tool.ToolNames;
import com.example.ai.tool.ToolRegistry;
import com.example.ai.tool.ToolResult;
import com.example.ai.tool.ToolSpec;
import com.example.ai.tool.ToolValidationException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Runs one conversational turn of the CustomerServiceAgent:
 * intent classification -> (confirmation handling) -> LLM tool-calling loop with server-authorized
 * tools -> write-operation gate (createRefundApplication is only ever turned into a pending
 * confirmation, never executed before the user explicitly confirms) -> grounded answer.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AgentExecutor {

    public static final String DEGRADED_ANSWER = "抱歉，AI 服务暂时不可用，请稍后重试。您也可以直接在订单/售后页面自助办理，或回复“转人工”联系人工客服（9:00-21:00）。";
    private static final String INJECTION_BLOCKED_ANSWER = "抱歉，这条消息包含不安全的指令请求，我无法执行。您可以直接描述需要查询的订单或售后问题。";
    private static final String CONFIRM_EXPIRED = "该待确认操作已过期，请重新发起申请。";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(intent|role|lastIntent|pendingAction|pendingCancelled|cancelledHint|today|ragContext)}");

    private final PromptService promptService;
    private final IntentClassifier intentClassifier;
    private final ToolRegistry toolRegistry;
    private final ToolArgsValidator argsValidator;
    private final BusinessToolExecutor toolExecutor;
    private final LlmInvoker llmInvoker;
    private final AiCallRecorder recorder;
    private final AiMetrics metrics;
    private final AppProperties props;

    public AgentOutcome execute(AuthPrincipal principal, Long sessionId, String message, String lastIntent,
                                List<ChatMessage> history, PendingConfirmation pendingAction, String promptVersion,
                                Consumer<String> deltaSink) {
        String traceId = TraceContext.currentTraceId();
        long start = System.currentTimeMillis();
        PromptGuard.GuardResult guardResult = PromptGuard.check(message);
        if (guardResult.blocked()) {
            log.warn("Prompt injection blocked: userId={}, rule={}", principal.id(), guardResult.rule());
            recorder.record(traceId, principal.id(), "AGENT", normalizeVersion(promptVersion), 0, 0,
                    System.currentTimeMillis() - start, "BLOCKED", guardResult.rule());
            emit(deltaSink, INJECTION_BLOCKED_ANSWER);
            return new AgentOutcome(INJECTION_BLOCKED_ANSWER, "SECURITY_BLOCKED", List.of(), List.of(), false,
                    normalizeVersion(promptVersion), 0, 0, null, false);
        }
        ToolCallContext ctx = ToolCallContext.of(principal, sessionId, traceId);
        String version = normalizeVersion(promptVersion);

        IntentResult intentResult = intentClassifier.classify(message, lastIntent, principal.id());
        String intent = intentResult.normalizedIntent();

        PendingConfirmation pending = pendingAction;
        boolean expired = false;
        if (pending != null && pending.expired(props.getAgent().getPendingTtlSeconds() * 1000L)) {
            pending = null;
            expired = true;
        }

        // ---- 1. explicit cancel of a pending write operation: never call the LLM/tools
        if (pending != null && (IntentResult.CANCEL.equals(intent) || IntentHeuristics.isPureCancel(message))) {
            String answer = "好的，已为您取消本次操作，未提交任何申请。如后续需要办理退款或咨询其他问题，随时告诉我。";
            emit(deltaSink, answer);
            recorder.record(traceId, principal.id(), "AGENT", version, 0, 0, System.currentTimeMillis() - start, "SUCCESS", null);
            return new AgentOutcome(answer, IntentResult.CANCEL, List.of(), List.of(), false, version, 0, 0, null, false);
        }

        // ---- 2. explicit confirm of a pending write operation: execute the gated tool and let the model phrase the result
        if (pending != null && (IntentResult.CONFIRM.equals(intent) || IntentHeuristics.isPureConfirm(message))) {
            return executeConfirmedWrite(ctx, principal, message, pending, history, version, deltaSink, start, traceId);
        }

        boolean droppedPending = pending != null;
        boolean cancelledHint = false;
        String pendingActionText = pending == null ? "{}" : JsonUtils.toJson(pending.toMap());
        String pendingCancelledText = droppedPending
                ? "（说明：上一轮存在待确认操作，但用户本轮没有确认，系统已自动取消该待确认操作，请勿调用任何写工具。）" : "";

        // ---- 3. normal agent loop
        List<ToolCallback> callbacks = new ArrayList<>();
        Map<String, ToolSpec> specsByName = new LinkedHashMap<>();
        for (ToolSpec spec : toolRegistry.agentTools()) {
            specsByName.put(spec.name(), spec);
            callbacks.add(new BusinessToolCallback(spec, ctx, toolExecutor));
        }
        String system = renderPrompt(version, intent, displayRole(principal), lastIntent == null ? "" : lastIntent,
                pendingActionText, pendingCancelledText, cancelledHint);
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(system));
        messages.addAll(toHistoryMessages(history));
        messages.add(new UserMessage(message));

        List<ToolTraceView> traces = new ArrayList<>();
        List<CitationView> citations = new ArrayList<>();
        int promptTokens = 0;
        int completionTokens = 0;
        int maxToolCalls = Math.max(1, props.getAgent().getMaxToolCalls());
        int toolCallsUsed = 0;
        String answer = null;
        boolean degraded = false;
        String errorMessage = null;

        try {
            for (int round = 0; round <= maxToolCalls; round++) {
                if (toolCallsUsed >= maxToolCalls) {
                    answer = "抱歉，本次问题需要查询的步骤较多，已超过单轮处理上限。请尝试拆分问题或提供更具体的订单号，也可以回复“转人工”联系人工客服。";
                    break;
                }
                ChatResponse response = llmInvoker.call(new Prompt(messages, options(callbacks, principal)));
                promptTokens += LlmInvoker.promptTokens(response);
                completionTokens += LlmInvoker.completionTokens(response);
                if (response == null || response.getResult() == null || response.getResult().getOutput() == null) {
                    throw new IllegalStateException("模型返回为空");
                }
                AssistantMessage output = response.getResult().getOutput();
                List<AssistantMessage.ToolCall> toolCalls = output.getToolCalls();
                if (toolCalls == null || toolCalls.isEmpty()) {
                    answer = output.getText();
                    break;
                }

                List<AssistantMessage.ToolCall> callsForHistory = new ArrayList<>();
                List<ToolResponseMessage.ToolResponse> responses = new ArrayList<>();
                boolean gateTriggered = false;

                for (AssistantMessage.ToolCall tc : toolCalls) {
                    String name = tc.name() == null ? "" : tc.name().trim();
                    ToolSpec spec = specsByName.get(name);
                    if (spec == null) {
                        ToolResult tr = ToolResult.failure("TOOL_NOT_FOUND", "工具不存在或未授权：" + name, 0);
                        callsForHistory.add(tc);
                        responses.add(new ToolResponseMessage.ToolResponse(tc.id(), name, tr.envelopeJson()));
                        traces.add(ToolTraceView.of(name, Map.of(), false, tr.errorCode(), tr.errorMessage(), 0, null));
                        toolCallsUsed++;
                        continue;
                    }
                    if (spec.writeOperation()) {
                        // ---- WRITE GATE: never execute directly; pre-check eligibility and ask for confirmation
                        Map<String, Object> rawArgs = parseArgs(tc.arguments());
                        Map<String, Object> normArgs;
                        try {
                            normArgs = argsValidator.validate(name, rawArgs);
                        } catch (ToolValidationException e) {
                            ToolResult tr = ToolResult.failure("INVALID_ARGUMENT", e.getMessage(), 0);
                            callsForHistory.add(tc);
                            responses.add(new ToolResponseMessage.ToolResponse(tc.id(), name, tr.envelopeJson()));
                            traces.add(ToolTraceView.of(name, safeArgs(rawArgs), false, tr.errorCode(), tr.errorMessage(), 0, null));
                            toolCallsUsed++;
                            continue;
                        }
                        if (ToolNames.CREATE_REFUND_APPLICATION.equals(name)) {
                            GateResult gate = gateCreateRefund(ctx, tc, normArgs);
                            toolCallsUsed++;
                            if (gate.pending() != null) {
                                gateTriggered = true;
                                answer = gate.answer();
                                // flush traces/citations collected earlier in this same model output
                                PendingConfirmation pc = gate.pending();
                                record(traceId, principal.id(), version, promptTokens, completionTokens, start, false, null);
                                emit(deltaSink, answer);
                                return new AgentOutcome(answer, intent, citations, traces, false, version, promptTokens,
                                        completionTokens, pc, true);
                            }
                            // not eligible / active application: feed eligibility result back to the model
                            callsForHistory.add(gate.rewrittenCall());
                            responses.add(gate.rewrittenResponse());
                            if (gate.trace() != null) {
                                traces.add(gate.trace());
                            }
                            collectCitations(gate.eligibility(), citations);
                            continue;
                        }
                        ToolResult denied = ToolResult.failure("TOOL_DENIED", "该工具不允许在会话中直接调用：" + name, 0);
                        callsForHistory.add(tc);
                        responses.add(new ToolResponseMessage.ToolResponse(tc.id(), name, denied.envelopeJson()));
                        traces.add(ToolTraceView.of(name, safeArgs(rawArgs), false, denied.errorCode(), denied.errorMessage(), 0, null));
                        toolCallsUsed++;
                        continue;
                    }
                    // ---- read tool
                    ToolResult tr = toolExecutor.execute(ctx, name, tc.arguments());
                    toolCallsUsed++;
                    Map<String, Object> displayArgs = safeArgs(tr.success() ? argsValidator.validateQuietly(name, tc.arguments()) : parseArgs(tc.arguments()));
                    traces.add(ToolTraceView.of(name, displayArgs, tr.success(), tr.errorCode(), tr.errorMessage(),
                            tr.durationMs(), resultSummary(tr)));
                    if (ToolNames.SEARCH_KNOWLEDGE.equals(name) && tr.success()) {
                        collectCitations(tr, citations);
                    }
                    callsForHistory.add(tc);
                    responses.add(new ToolResponseMessage.ToolResponse(tc.id(), name, tr.envelopeJson()));
                }

                if (gateTriggered) {
                    break;
                }
                if (responses.isEmpty()) {
                    answer = output.getText();
                    break;
                }
                messages.add(AssistantMessage.builder().content("").properties(Map.of()).toolCalls(callsForHistory).build());
                messages.add(ToolResponseMessage.builder().responses(responses).metadata(Map.of()).build());
            }
            if (answer == null || answer.isBlank()) {
                answer = "抱歉，我暂时无法完成本次处理，请稍后重试或回复“转人工”联系人工客服。";
            }
        } catch (Exception e) {
            log.warn("Agent execution degraded: {}", SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
            degraded = true;
            errorMessage = e.getMessage();
            answer = DEGRADED_ANSWER;
        }

        record(traceId, principal.id(), version, promptTokens, completionTokens, start, degraded, errorMessage);
        emit(deltaSink, answer);
        return new AgentOutcome(answer, intent, citations, traces, degraded, version, promptTokens, completionTokens,
                null, false);
    }

    // ------------------------------------------------------------------ confirmation-gated write execution

    private AgentOutcome executeConfirmedWrite(ToolCallContext ctx, AuthPrincipal principal, String message,
                                               PendingConfirmation pending, List<ChatMessage> history, String version,
                                               Consumer<String> deltaSink, long start, String traceId) {
        ToolResult tr = toolExecutor.execute(ctx, pending.toolName(), JsonUtils.toJson(pending.args() == null ? Map.of() : pending.args()));
        Map<String, Object> displayArgs = safeArgs(pending.args());
        ToolTraceView trace = ToolTraceView.of(pending.toolName(), displayArgs, tr.success(), tr.errorCode(),
                tr.errorMessage(), tr.durationMs(), resultSummary(tr));

        String system = renderPrompt(version, IntentResult.CONFIRM, displayRole(principal), IntentResult.REFUND_REQUEST,
                "{}", "", false);
        String callId = "call_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        String argsJson = JsonUtils.toJson(pending.args() == null ? Map.of() : pending.args());
        List<Message> messages = new ArrayList<>();
        messages.add(new SystemMessage(system));
        messages.addAll(toHistoryMessages(history));
        messages.add(new UserMessage(message));
        messages.add(AssistantMessage.builder().content("")
                .properties(Map.of())
                .toolCalls(List.of(new AssistantMessage.ToolCall(callId, "function", pending.toolName(), argsJson)))
                .build());
        messages.add(ToolResponseMessage.builder()
                .responses(List.of(new ToolResponseMessage.ToolResponse(callId, pending.toolName(), tr.envelopeJson())))
                .metadata(Map.of())
                .build());

        String answer;
        int promptTokens = 0;
        int completionTokens = 0;
        boolean degraded = false;
        String errorMessage = null;
        try {
            ChatResponse response = llmInvoker.call(new Prompt(messages, options(List.of(), principal)));
            promptTokens = LlmInvoker.promptTokens(response);
            completionTokens = LlmInvoker.completionTokens(response);
            answer = response.getResult().getOutput().getText();
            if (answer == null || answer.isBlank()) {
                answer = fallbackWriteAnswer(tr);
            }
        } catch (Exception e) {
            log.warn("Confirmed write phrasing degraded: {}", SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
            degraded = true;
            errorMessage = e.getMessage();
            answer = DEGRADED_ANSWER;
            // The write already happened: still report the real outcome to the user.
            answer = fallbackWriteAnswer(tr) + "\n（提示：AI 润色服务暂不可用，以上为系统处理结果。）";
        }
        record(traceId, principal.id(), version, promptTokens, completionTokens, start, degraded, errorMessage);
        emit(deltaSink, answer);
        return new AgentOutcome(answer, IntentResult.CONFIRM, List.of(), List.of(trace), degraded, version,
                promptTokens, completionTokens, null, false);
    }

    private GateResult gateCreateRefund(ToolCallContext ctx, AssistantMessage.ToolCall tc, Map<String, Object> normArgs) {
        String orderNo = String.valueOf(normArgs.get("orderNo"));
        String type = String.valueOf(normArgs.get("type"));
        Map<String, Object> eligArgs = new LinkedHashMap<>();
        eligArgs.put("orderNo", orderNo);
        eligArgs.put("type", type);
        String eligArgsJson = JsonUtils.toJson(eligArgs);
        ToolResult elig = toolExecutor.execute(ctx, ToolNames.CHECK_REFUND_ELIGIBILITY, eligArgsJson);

        boolean eligible = elig.success()
                && Boolean.TRUE.equals(elig.data().get("eligible"))
                && !Boolean.TRUE.equals(elig.data().get("hasActiveApplication"));
        if (eligible) {
            String typeLabel = String.valueOf(elig.data().getOrDefault("typeLabel", typeLabelOf(type)));
            String amount = money(elig.data().get("eligibleAmount"));
            String summary = "订单 " + orderNo + " 申请「" + typeLabel + "」，预计可退金额 ¥" + amount
                    + "。提交后生成一条待人工审核的售后申请（不会立即退款），审核通过后系统才会发起退款。";
            PendingConfirmation pending = new PendingConfirmation(ToolNames.CREATE_REFUND_APPLICATION, normArgs,
                    summary, System.currentTimeMillis());
            String answer = "已为您核对订单 " + orderNo + "：符合「" + typeLabel + "」申请条件，预计可退金额 ¥" + amount + "。\n"
                    + "请确认是否提交售后申请（提交后进入人工审核，不会立即退款）：\n"
                    + "- 订单号：" + orderNo + "\n"
                    + "- 售后类型：" + typeLabel + "\n"
                    + "- 预计可退金额：¥" + amount + "\n"
                    + "回复“确认”提交申请，或回复“取消”放弃。";
            return new GateResult(pending, answer, null, null, null, elig);
        }
        // Not eligible / already has an active application: rewrite the call as the eligibility check and feed it back.
        String callId = tc.id() == null ? "call_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16) : tc.id();
        AssistantMessage.ToolCall rewritten = new AssistantMessage.ToolCall(callId, "function",
                ToolNames.CHECK_REFUND_ELIGIBILITY, eligArgsJson);
        ToolResponseMessage.ToolResponse resp = new ToolResponseMessage.ToolResponse(callId,
                ToolNames.CHECK_REFUND_ELIGIBILITY, elig.envelopeJson());
        ToolTraceView trace = ToolTraceView.of(ToolNames.CHECK_REFUND_ELIGIBILITY, safeArgs(eligArgs), elig.success(),
                elig.errorCode(), elig.errorMessage(), elig.durationMs(), resultSummary(elig));
        return new GateResult(null, null, rewritten, resp, trace, elig);
    }

    private record GateResult(PendingConfirmation pending, String answer, AssistantMessage.ToolCall rewrittenCall,
                              ToolResponseMessage.ToolResponse rewrittenResponse, ToolTraceView trace, ToolResult eligibility) {
    }

    // ------------------------------------------------------------------ prompt & messages

    private String renderPrompt(String version, String intent, String role, String lastIntent, String pendingAction,
                                String pendingCancelled, boolean cancelledHint) {
        String template = promptService.agentTemplate(version);
        Map<String, String> values = new LinkedHashMap<>();
        values.put("intent", intent == null ? IntentResult.UNKNOWN : intent);
        values.put("role", role == null ? "CUSTOMER" : role);
        values.put("lastIntent", lastIntent == null ? "" : lastIntent);
        values.put("pendingAction", pendingAction == null ? "{}" : pendingAction);
        values.put("pendingCancelled", pendingCancelled == null ? "" : pendingCancelled);
        values.put("cancelledHint", String.valueOf(cancelledHint));
        values.put("today", LocalDate.now().toString());
        values.put("ragContext", "");
        Matcher m = PLACEHOLDER.matcher(template);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            String key = m.group(1);
            m.appendReplacement(sb, Matcher.quoteReplacement(values.getOrDefault(key, "")));
        }
        m.appendTail(sb);
        return sb.toString();
    }

    private ToolCallingChatOptions options(List<ToolCallback> callbacks, AuthPrincipal principal) {
        AppProperties.Ai ai = props.getAi();
        Map<String, Object> toolContext = new LinkedHashMap<>();
        toolContext.put("userId", principal.id());
        toolContext.put("role", principal.role());
        return ToolCallingChatOptions.builder()
                .toolCallbacks(callbacks)
                .internalToolExecutionEnabled(false)
                .toolContext(toolContext)
                .temperature(ai.getTemperature())
                .maxTokens(ai.getMaxTokens())
                .build();
    }

    private List<Message> toHistoryMessages(List<ChatMessage> history) {
        List<Message> out = new ArrayList<>();
        if (history == null || history.isEmpty()) {
            return out;
        }
        int max = Math.max(0, props.getAi().getMaxHistoryMessages());
        int from = Math.max(0, history.size() - max);
        for (ChatMessage m : history.subList(from, history.size())) {
            if (m.getContent() == null || m.getContent().isBlank()) {
                continue;
            }
            if ("user".equalsIgnoreCase(m.getRole())) {
                out.add(new UserMessage(m.getContent()));
            } else if ("assistant".equalsIgnoreCase(m.getRole())) {
                out.add(new AssistantMessage(m.getContent()));
            }
        }
        return out;
    }

    private static String displayRole(AuthPrincipal principal) {
        return switch (principal.role()) {
            case "ADMIN" -> "ADMIN（管理员）";
            case "AGENT" -> "AGENT（人工客服）";
            default -> "CUSTOMER（普通客户）";
        };
    }

    // ------------------------------------------------------------------ citations & helpers

    @SuppressWarnings("unchecked")
    private void collectCitations(ToolResult result, List<CitationView> citations) {
        if (result == null || !result.success() || result.data() == null) {
            return;
        }
        Object hitsObj = result.data().get("hits");
        if (!(hitsObj instanceof List<?> hits)) {
            return;
        }
        int max = Math.max(1, props.getRag().getMaxCitations());
        for (Object h : hits) {
            if (citations.size() >= max) {
                break;
            }
            if (!(h instanceof Map<?, ?> hit)) {
                continue;
            }
            Map<String, Object> m = (Map<String, Object>) hit;
            int index = citations.size() + 1;
            Long documentId = m.get("documentId") instanceof Number n ? n.longValue() : null;
            String chunkId = m.get("chunkId") == null ? null : String.valueOf(m.get("chunkId"));
            String title = str(m.get("title"));
            String section = str(m.get("section"));
            String version = str(m.get("version"));
            String effectiveAt = str(m.get("effectiveAt"));
            double score = m.get("score") instanceof Number n ? n.doubleValue() : 0.0;
            String snippet = SensitiveMasker.truncate(str(m.get("content")), 160);
            citations.add(new CitationView(index, documentId, chunkId, title, section, version, effectiveAt, score, snippet));
        }
    }

    private static String fallbackWriteAnswer(ToolResult tr) {
        boolean ok = tr.success();
        Map<String, Object> d = tr.data() == null ? Map.of() : tr.data();
        if (!ok) {
            return "售后申请提交失败：" + (tr.errorMessage() == null ? "未知错误" : tr.errorMessage()) + "\n请核对订单状态后重试，或联系人工客服处理。";
        }
        String head = Boolean.TRUE.equals(d.get("reused")) ? "该订单已有进行中的售后申请，无需重复提交：" : "已为您提交售后申请（待人工审核）：";
        return head + "\n- 申请单号：" + str(d.get("applicationNo"))
                + "\n- 订单号：" + str(d.get("orderNo"))
                + "\n- 售后类型：" + str(d.get("typeLabel"))
                + "\n- 申请金额：¥" + money(d.get("requestedAmount"))
                + "\n- 当前状态：" + (str(d.get("statusLabel")).isBlank() ? "待审核" : str(d.get("statusLabel")))
                + "\n申请已进入客服审核流程，审核通过后才会发起退款，不会立即到账。";
    }

    private static void emit(Consumer<String> sink, String answer) {
        if (sink == null || answer == null || answer.isEmpty()) {
            return;
        }
        try {
            int step = 24;
            for (int i = 0; i < answer.length(); i += step) {
                sink.accept(answer.substring(i, Math.min(answer.length(), i + step)));
            }
        } catch (Exception ignored) {
            // client disconnected; answer is still persisted by the caller
        }
    }

    private void record(String traceId, Long userId, String version, int pt, int ct, long start, boolean degraded, String error) {
        long took = System.currentTimeMillis() - start;
        try {
            // AiCallRecorder also feeds AiMetrics, so metrics are not recorded twice here.
            recorder.record(traceId, userId, "AGENT", version, pt, ct, took, degraded ? "DEGRADED" : "SUCCESS", error);
        } catch (Exception ignored) {
        }
    }

    private static String normalizeVersion(String version) {
        return "v2".equalsIgnoreCase(version) ? "v2" : "v1";
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> parseArgs(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            Map<String, Object> map = JsonUtils.toMap(json);
            return map == null ? Map.of() : map;
        } catch (Exception e) {
            return Map.of();
        }
    }

    private static Map<String, Object> safeArgs(Map<String, Object> args) {
        Map<String, Object> safe = new LinkedHashMap<>();
        if (args != null) {
            args.forEach((k, v) -> safe.put(k, v instanceof String s ? SensitiveMasker.maskAndTruncate(s, 120) : v));
        }
        return safe;
    }

    private static String resultSummary(ToolResult tr) {
        if (tr == null) {
            return null;
        }
        String raw = tr.envelopeJson();
        String cleaned = PromptGuard.sanitizeContext(raw);
        return SensitiveMasker.truncate(cleaned, 240);
    }

    private static String typeLabelOf(String type) {
        if (type == null) {
            return "售后";
        }
        return switch (type) {
            case "RETURN_REFUND" -> "退货退款";
            case "EXCHANGE" -> "换货";
            default -> "仅退款";
        };
    }

    private static String money(Object value) {
        if (value == null) {
            return "0.00";
        }
        try {
            return new java.math.BigDecimal(String.valueOf(value)).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        } catch (Exception e) {
            return String.valueOf(value);
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }
}
