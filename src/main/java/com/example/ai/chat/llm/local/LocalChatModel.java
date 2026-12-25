package com.example.ai.chat.llm.local;

import com.example.ai.chat.IntentHeuristics;
import com.example.ai.chat.IntentResult;
import com.example.ai.common.util.JsonUtils;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatGenerationMetadata;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.DefaultUsage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Deterministic rule-based ChatModel used when {@code app.ai.provider=local} (demo / offline / tests).
 * It emits the same message protocol as a real tool-calling LLM: tool calls are returned to the caller
 * (internal tool execution is disabled) and the caller feeds tool results back for the next turn.
 *
 * <p>Supported protocol modes:
 * <ul>
 *   <li>{@link #STRUCTURED_MARKER}: structured intent JSON (used by IntentClassifier).</li>
 *   <li>{@link #RAG_DIRECT_MARKER}: RAG answer synthesized from 【知识库资料开始】..【知识库资料结束】.</li>
 *   <li>Agent tool loop: reads [INTENT] / [PENDING_ACTION] / [CANCELLED_HINT] from the system message and
 *       calls queryOrder / queryLogistics / searchKnowledge / checkRefundEligibility /
 *       createRefundApplication / queryAfterSales, then turns tool results into a grounded answer.</li>
 * </ul>
 */
public class LocalChatModel implements ChatModel {

    public static final String STRUCTURED_MARKER = "[STRUCTURED-OUTPUT:intent]";
    public static final String RAG_DIRECT_MARKER = "[RAG_DIRECT]";
    public static final String NO_ANSWER = "根据现有知识库无法确认该问题的答案，建议联系人工客服获取准确信息。";

    private static final String GREETING_TEXT = "您好！我是 AI 客服助手，可以帮您查询订单、查看物流、咨询售后政策，或协助申请退款/退货/换货（提交后需人工审核）。请问有什么可以帮您？";
    private static final String HUMAN_TEXT = "好的，正在为您转接人工客服。人工客服工作时间为每天 9:00-21:00，您也可以在“我的订单”页面自助提交售后申请。";
    private static final String FALLBACK_TEXT = "抱歉，我暂时无法理解您的需求。我可以帮您：\n1. 查询订单（请提供订单号，或说“查我的订单”）\n2. 查询物流（例如“查一下订单 SO... 的物流”）\n3. 咨询售后政策（例如“退货需要什么条件”）\n4. 申请退款/退货/换货（例如“我要对订单 SO... 申请退货”，提交后需人工审核）\n5. 查询售后进度（例如“查一下我的售后申请进度”）\n如需人工协助，请回复“转人工”。";

    private record Executed(AssistantMessage.ToolCall call, String response) {
    }

    private record Entry(String documentId, String title, String section, String version, String effective, String content) {
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        List<Message> messages = prompt.getInstructions();
        String system = joinSystem(messages);
        String userText = findLastUserText(messages);

        if (system.contains(STRUCTURED_MARKER)) {
            String lastIntent = extractTag(system, "LAST_INTENT");
            IntentResult result = IntentHeuristics.classify(userText, lastIntent);
            String json = JsonUtils.toJson(result);
            return textResponse(json, estimateTokens(system + userText), estimateTokens(json));
        }
        if (system.contains(RAG_DIRECT_MARKER) || (system.contains("【知识库资料开始】") && system.contains("【知识库资料结束】"))) {
            String context = extractBlock(system, "【知识库资料开始】", "【知识库资料结束】");
            String answer = synthesize(userText, context);
            return textResponse(answer, estimateTokens(system + userText), estimateTokens(answer));
        }
        return agentTurn(prompt, system, userText);
    }

    // ------------------------------------------------------------------ agent loop

    private ChatResponse agentTurn(Prompt prompt, String system, String userText) {
        List<Message> messages = prompt.getInstructions();
        Set<String> tools = availableTools(prompt);
        List<Executed> executed = collectExecuted(messages);

        String intent = defaultIfBlank(extractTag(system, "INTENT"), IntentHeuristics.classify(userText).normalizedIntent());
        // [INTENT] may carry "REFUND_REQUEST (confidence=0.90)" — keep only the token.
        int space = intent.indexOf(' ');
        if (space > 0) {
            intent = intent.substring(0, space).trim();
        }
        boolean cancelledHint = "true".equalsIgnoreCase(extractTag(system, "CANCELLED_HINT"));
        Map<String, Object> pending = parseMapOrNull(extractBlock(system, "[PENDING_ACTION]", "[/PENDING_ACTION]"));
        int promptTokens = estimateTokens(system + userText);

        if (executed.isEmpty()) {
            if (cancelledHint) {
                return finish("好的，已为您取消本次操作，未提交任何申请。如后续需要办理退款或咨询其他问题，随时告诉我。", promptTokens);
            }
            if (pending != null && IntentHeuristics.isPureConfirm(userText) && tools.contains("createRefundApplication")) {
                return toolCall("createRefundApplication", pendingArgs(pending), promptTokens);
            }
            switch (intent) {
                case IntentResult.GREETING:
                    return finish(GREETING_TEXT, promptTokens);
                case IntentResult.HUMAN_SERVICE:
                    return finish(HUMAN_TEXT, promptTokens);
                case IntentResult.CANCEL:
                    return finish("好的，已取消本次操作。如后续需要办理退款或咨询其他问题，随时告诉我。", promptTokens);
                case IntentResult.CONFIRM:
                    return finish("当前没有待确认的操作。您可以告诉我需要办理的业务，例如查询订单、查看物流或申请退款。", promptTokens);
                case IntentResult.KNOWLEDGE:
                    if (tools.contains("searchKnowledge")) {
                        Map<String, Object> a = new LinkedHashMap<>();
                        a.put("query", userText);
                        a.put("topK", 5);
                        return toolCall("searchKnowledge", a, promptTokens);
                    }
                    return finish(NO_ANSWER, promptTokens);
                case IntentResult.ORDER_QUERY: {
                    String orderNo = IntentHeuristics.extractOrderNo(userText);
                    if (orderNo != null && tools.contains("queryOrder")) {
                        return toolCall("queryOrder", args("orderNo", orderNo), promptTokens);
                    }
                    if (tools.contains("queryOrder")) {
                        return toolCall("queryOrder", args("limit", 5), promptTokens);
                    }
                    return finish("请提供需要查询的订单号（例如 SO202612010001），我来帮您查询。", promptTokens);
                }
                case IntentResult.LOGISTICS_QUERY: {
                    String orderNo = IntentHeuristics.extractOrderNo(userText);
                    String trackingNo = IntentHeuristics.extractTrackingNo(userText);
                    if (orderNo != null || trackingNo != null) {
                        if (tools.contains("queryLogistics")) {
                            return toolCall("queryLogistics", args("orderNoOrTracking", orderNo != null ? orderNo : trackingNo), promptTokens);
                        }
                        return finish("暂时无法查询物流信息，请稍后重试或联系人工客服。", promptTokens);
                    }
                    if (tools.contains("queryOrder")) {
                        return toolCall("queryOrder", args("limit", 5), promptTokens);
                    }
                    return finish("请提供需要查询物流的订单号或物流单号（例如 SO202612010001 或 SF123456789012），我来帮您查询。", promptTokens);
                }
                case IntentResult.REFUND_REQUEST: {
                    String orderNo = IntentHeuristics.extractOrderNo(userText);
                    boolean progressAsk = isProgressQuestion(userText);
                    if (progressAsk && tools.contains("queryAfterSales")) {
                        Map<String, Object> a = new LinkedHashMap<>();
                        if (orderNo != null) {
                            a.put("orderNo", orderNo);
                        }
                        a.put("limit", 5);
                        return toolCall("queryAfterSales", a, promptTokens);
                    }
                    if (orderNo == null) {
                        if (tools.contains("queryOrder")) {
                            return toolCall("queryOrder", args("limit", 5), promptTokens);
                        }
                        return finish("请提供需要申请售后的订单号（例如 SO202612010001），并说明是退款、退货还是换货，我来帮您核实是否符合申请条件。", promptTokens);
                    }
                    String type = IntentHeuristics.extractAfterSalesType(userText);
                    if (tools.contains("checkRefundEligibility")) {
                        Map<String, Object> a = new LinkedHashMap<>();
                        a.put("orderNo", orderNo);
                        a.put("type", type);
                        return toolCall("checkRefundEligibility", a, promptTokens);
                    }
                    return finish("暂时无法核实售后资格，请稍后重试或联系人工客服。", promptTokens);
                }
                default:
                    if (tools.contains("searchKnowledge")) {
                        Map<String, Object> a = new LinkedHashMap<>();
                        a.put("query", userText);
                        a.put("topK", 5);
                        return toolCall("searchKnowledge", a, promptTokens);
                    }
                    return finish(FALLBACK_TEXT, promptTokens);
            }
        }

        Executed last = executed.get(executed.size() - 1);
        Map<String, Object> envelope = parseMapOrNull(last.response());
        boolean ok = envelope != null && Boolean.TRUE.equals(envelope.get("success"));
        Map<String, Object> data = envelope == null ? Map.of() : asMap(envelope.get("data"));
        String error = envelope == null ? truncate(last.response(), 160)
                : (envelope.get("error") == null ? "未知错误" : String.valueOf(envelope.get("error")));
        String toolName = last.call().name() == null ? "" : last.call().name();

        switch (toolName) {
            case "queryOrder": {
                if (!ok) {
                    return finish("未能查询到相关订单：" + error + "。请确认订单号是否正确（普通用户只能查询本人账号下的订单）。", promptTokens);
                }
                if (data.containsKey("orders")) {
                    List<Map<String, Object>> orders = asList(data.get("orders"));
                    if (IntentResult.LOGISTICS_QUERY.equals(intent) && tools.contains("queryLogistics")) {
                        Map<String, Object> chosen = pickOrderForLogistics(orders);
                        if (chosen != null) {
                            return toolCall("queryLogistics", args("orderNo", str(chosen.get("orderNo"))), promptTokens);
                        }
                        return finish("您近期的订单暂时没有已发货的物流记录。如需查询其他订单，请提供订单号或物流单号。", promptTokens);
                    }
                    if (IntentResult.REFUND_REQUEST.equals(intent)) {
                        if (orders.isEmpty()) {
                            return finish("您暂无可申请售后的订单。如确认订单号无误，请提供订单号（SO 开头）我再帮您核实。", promptTokens);
                        }
                        return finish(formatOrderList(orders, userText)
                                + "\n请告诉我需要为哪一笔订单申请售后，以及是仅退款（REFUND_ONLY）、退货退款（RETURN_REFUND）还是换货（EXCHANGE）。", promptTokens);
                    }
                    return finish(formatOrderList(orders, userText), promptTokens);
                }
                return finish(formatOrderDetail(data, userText), promptTokens);
            }
            case "queryLogistics": {
                if (!ok) {
                    return finish("暂时无法查询该订单的物流信息：" + error + "。", promptTokens);
                }
                return finish(formatLogistics(data), promptTokens);
            }
            case "checkRefundEligibility": {
                if (!ok) {
                    return finish("核实售后资格时出现问题：" + error + "。请稍后重试或联系人工客服。", promptTokens);
                }
                String orderNo = str(data.get("orderNo"));
                String typeLabel = defaultIfBlank(str(data.get("typeLabel")), "售后");
                boolean eligible = Boolean.TRUE.equals(data.get("eligible"));
                if (!eligible) {
                    return finish("抱歉，订单 " + orderNo + " 暂不符合「" + typeLabel + "」申请条件。\n原因：" + str(data.get("reason"))
                            + "\n如有疑问，可联系人工客服进一步核实。", promptTokens);
                }
                if (Boolean.TRUE.equals(data.get("hasActiveApplication"))) {
                    return finish("订单 " + orderNo + " 已有一条正在处理中的售后申请（申请单号："
                            + defaultIfBlank(str(data.get("activeApplicationNo")), "—") + "），无需重复提交。\n您可以说“查一下售后进度”了解处理情况。", promptTokens);
                }
                if (tools.contains("createRefundApplication")) {
                    Map<String, Object> a = new LinkedHashMap<>();
                    a.put("orderNo", orderNo);
                    a.put("type", defaultIfBlank(str(data.get("type")), IntentHeuristics.extractAfterSalesType(userText)));
                    a.put("reason", "用户申请" + typeLabel);
                    return toolCall("createRefundApplication", a, promptTokens);
                }
                return finish("订单 " + orderNo + " 符合「" + typeLabel + "」申请条件，预计可退金额 ¥" + money(data.get("eligibleAmount"))
                        + "。请回复“确认”提交申请，或回复“取消”放弃。", promptTokens);
            }
            case "createRefundApplication": {
                if (!ok) {
                    return finish("售后申请提交失败：" + error + "\n请核对订单状态后重试，或联系人工客服处理。", promptTokens);
                }
                boolean reused = Boolean.TRUE.equals(data.get("reused"));
                StringBuilder sb = new StringBuilder();
                sb.append(reused ? "该订单已有进行中的售后申请，无需重复提交：\n" : "已为您提交售后申请（待人工审核）：\n");
                sb.append("- 申请单号：").append(str(data.get("applicationNo"))).append("\n");
                sb.append("- 订单号：").append(str(data.get("orderNo"))).append("\n");
                sb.append("- 售后类型：").append(str(data.get("typeLabel"))).append("\n");
                sb.append("- 申请金额：¥").append(money(data.get("requestedAmount"))).append("\n");
                sb.append("- 当前状态：").append(defaultIfBlank(str(data.get("statusLabel")), "待审核")).append("\n");
                sb.append("申请已进入客服审核流程，审核通过后才会发起退款，不会立即到账。您可以在“我的售后”中查看进度。");
                return finish(sb.toString(), promptTokens);
            }
            case "searchKnowledge": {
                if (!ok) {
                    return finish("知识库检索失败：" + error + "。建议稍后重试或联系人工客服。", promptTokens);
                }
                List<Map<String, Object>> hits = asList(data.get("hits"));
                return finish(synthesizeFromHits(hits, userText), promptTokens);
            }
            case "queryAfterSales": {
                if (!ok) {
                    return finish("暂时无法查询售后申请：" + error + "。请稍后重试或联系人工客服。", promptTokens);
                }
                List<Map<String, Object>> apps = asList(data.get("applications"));
                return finish(formatAfterSalesList(apps), promptTokens);
            }
            default:
                return finish(FALLBACK_TEXT, promptTokens);
        }
    }

    private static boolean isProgressQuestion(String userText) {
        if (userText == null) {
            return false;
        }
        return userText.contains("进度") || userText.contains("申请记录") || userText.contains("审核结果")
                || userText.contains("处理结果") || userText.contains("通过了吗") || userText.contains("到账了吗")
                || userText.contains("退了吗") || userText.contains("退款到账");
    }

    private Map<String, Object> pendingArgs(Map<String, Object> pending) {
        Map<String, Object> a = new LinkedHashMap<>();
        a.put("orderNo", pending.get("orderNo"));
        a.put("type", defaultIfBlank(str(pending.get("type")), defaultIfBlank(str(pending.get("afterSalesType")), "REFUND_ONLY")));
        a.put("reason", defaultIfBlank(str(pending.get("reason")), "用户通过智能客服申请售后"));
        if (pending.get("requestedAmount") != null) {
            a.put("requestedAmount", pending.get("requestedAmount"));
        }
        return a;
    }

    // ------------------------------------------------------------------ formatting

    private String formatOrderList(List<Map<String, Object>> orders, String userText) {
        StringBuilder sb = new StringBuilder();
        if (orders.isEmpty()) {
            return "您暂无可查询的订单。如果您提供订单号，我也可以帮您核实。";
        }
        sb.append("您近期共有 ").append(orders.size()).append(" 笔订单：");
        int i = 1;
        for (Map<String, Object> o : orders) {
            sb.append("\n").append(i++).append(". 订单号 ").append(str(o.get("orderNo")))
                    .append(" | 状态：").append(defaultIfBlank(str(o.get("statusLabel")), str(o.get("status"))))
                    .append(" | 实付 ¥").append(money(o.get("payableAmount")));
            String summary = str(o.get("itemSummary"));
            if (!summary.isBlank()) {
                sb.append(" | 商品：").append(summary);
            }
            String orderTime = str(o.get("orderTime"));
            if (!orderTime.isBlank()) {
                sb.append(" | 下单时间：").append(shortTime(orderTime));
            }
        }
        sb.append("\n如需查看某笔订单的详情、物流或申请售后，请告诉我对应的订单号。");
        if (userText != null && userText.contains("取消")) {
            sb.append("\n如需取消订单，请在订单详情页操作或联系人工客服（订单能否取消取决于当前状态）。");
        }
        return sb.toString();
    }

    private String formatOrderDetail(Map<String, Object> d, String userText) {
        String status = str(d.get("status"));
        String statusLabel = defaultIfBlank(str(d.get("statusLabel")), status);
        StringBuilder sb = new StringBuilder();
        sb.append("订单号：").append(str(d.get("orderNo"))).append("\n");
        sb.append("订单状态：").append(statusLabel).append("（").append(status).append("）\n");
        sb.append("实付金额：¥").append(money(d.get("payableAmount")))
                .append("（已退款：¥").append(money(d.get("refundedAmount"))).append("）\n");
        String orderTime = str(d.get("orderTime"));
        if (!orderTime.isBlank()) {
            sb.append("下单时间：").append(shortTime(orderTime)).append("\n");
        }
        if (!str(d.get("payTime")).isBlank()) {
            sb.append("支付时间：").append(shortTime(str(d.get("payTime")))).append("\n");
        }
        if (!str(d.get("shipTime")).isBlank()) {
            sb.append("发货时间：").append(shortTime(str(d.get("shipTime")))).append("\n");
        }
        if (!str(d.get("completeTime")).isBlank()) {
            sb.append("完成时间：").append(shortTime(str(d.get("completeTime")))).append("\n");
        }
        String receiver = str(d.get("receiverName"));
        String phone = maskPhone(str(d.get("receiverPhone")));
        String address = str(d.get("receiverAddress"));
        if (!receiver.isBlank()) {
            sb.append("收货信息：").append(receiver).append(" ").append(phone).append(" ").append(address).append("\n");
        }
        List<Map<String, Object>> items = asList(d.get("items"));
        if (!items.isEmpty()) {
            sb.append("商品清单：\n");
            for (Map<String, Object> it : items) {
                sb.append("- ").append(str(it.get("productName")));
                String sku = str(it.get("skuName"));
                if (!sku.isBlank()) {
                    sb.append("（").append(sku).append("）");
                }
                sb.append(" x").append(intStr(it.get("quantity")))
                        .append("  ¥").append(money(it.get("subtotal"))).append("\n");
            }
        }
        String hint = orderHint(status, userText);
        if (!hint.isBlank()) {
            sb.append("\n").append(hint);
        }
        return sb.toString().trim();
    }

    private String orderHint(String status, String userText) {
        if ("PENDING_PAYMENT".equals(status)) {
            return "提示：该订单尚未支付，完成支付后商家才会安排发货。";
        }
        if ("PAID".equals(status)) {
            if (userText != null && (userText.contains("没发") || userText.contains("还没") || userText.contains("为什么") || userText.contains("催") || userText.contains("什么时候发"))) {
                return "提示：该订单已支付，目前处于商家备货中，一般会在 48 小时内发货；若超过 48 小时仍未发货，建议联系人工客服。";
            }
            return "提示：订单已支付，商家正在备货中，一般会在 48 小时内发货。";
        }
        if ("SHIPPED".equals(status)) {
            return "提示：包裹已发出，您可以说“查物流”或提供订单号查询最新物流轨迹。";
        }
        if ("COMPLETED".equals(status)) {
            return "提示：订单已签收完成。如商品有质量问题或需要退换货，可以告诉我为您核实售后资格。";
        }
        if ("REFUNDING".equals(status)) {
            return "提示：该订单正在退款处理中，审核通过后款项将原路退回。";
        }
        if ("REFUNDED".equals(status)) {
            return "提示：该订单已完成退款。";
        }
        if ("CANCELLED".equals(status)) {
            return "提示：该订单已取消。";
        }
        return "";
    }

    private String formatLogistics(Map<String, Object> d) {
        if (Boolean.FALSE.equals(d.get("shipped"))) {
            return "订单 " + str(d.get("orderNo")) + " 尚未发货，暂无物流信息。" + defaultIfBlank(str(d.get("hint")), "请耐心等待发货。");
        }
        StringBuilder sb = new StringBuilder();
        sb.append("订单 ").append(str(d.get("orderNo"))).append(" 的物流信息如下：\n");
        sb.append("- 承运商：").append(str(d.get("carrier"))).append("\n");
        sb.append("- 物流单号：").append(str(d.get("trackingNo"))).append("\n");
        sb.append("- 当前状态：").append(defaultIfBlank(str(d.get("statusLabel")), str(d.get("status")))).append("\n");
        if (!str(d.get("shippedAt")).isBlank()) {
            sb.append("- 发货时间：").append(shortTime(str(d.get("shippedAt")))).append("\n");
        }
        if (!str(d.get("deliveredAt")).isBlank()) {
            sb.append("- 签收时间：").append(shortTime(str(d.get("deliveredAt")))).append("\n");
        }
        List<Map<String, Object>> tracks = asList(d.get("tracks"));
        if (tracks.isEmpty()) {
            sb.append("暂无物流轨迹记录，包裹可能刚刚揽收，请稍后再查询。");
        } else {
            sb.append("最新物流轨迹：\n");
            int limit = Math.min(4, tracks.size());
            for (int i = 0; i < limit; i++) {
                Map<String, Object> t = tracks.get(i);
                sb.append(i + 1).append(". ").append(shortTime(str(t.get("trackTime")))).append(" ")
                        .append(str(t.get("location"))).append("：").append(str(t.get("description"))).append("\n");
            }
            String status = str(d.get("status"));
            if ("SIGNED".equals(status)) {
                sb.append("包裹已签收完成。如未收到商品或有其他问题，请及时联系人工客服。");
            } else {
                sb.append("包裹运输正常，请耐心等待。");
            }
        }
        return sb.toString().trim();
    }

    private String formatAfterSalesList(List<Map<String, Object>> apps) {
        if (apps.isEmpty()) {
            return "您暂时没有售后申请记录。如需申请退款、退货或换货，请告诉我要办理的订单号。";
        }
        StringBuilder sb = new StringBuilder("您的售后申请记录如下：\n");
        int i = 1;
        for (Map<String, Object> a : apps) {
            sb.append(i++).append(". 申请单号 ").append(str(a.get("applicationNo")))
                    .append(" | 订单号 ").append(str(a.get("orderNo")))
                    .append(" | 类型：").append(defaultIfBlank(str(a.get("typeLabel")), str(a.get("type"))))
                    .append(" | 状态：").append(defaultIfBlank(str(a.get("statusLabel")), str(a.get("status"))))
                    .append(" | 申请金额 ¥").append(money(a.get("requestedAmount")));
            String approved = str(a.get("approvedAmount"));
            if (!approved.isBlank() && !"0.00".equals(approved)) {
                sb.append(" | 审核金额 ¥").append(money(approved));
            }
            String reason = str(a.get("statusReason"));
            if (!reason.isBlank()) {
                sb.append(" | 说明：").append(reason);
            }
            if (!str(a.get("refundNo")).isBlank()) {
                sb.append(" | 退款单 ").append(str(a.get("refundNo")))
                        .append("（").append(defaultIfBlank(str(a.get("refundStatusLabel")), str(a.get("refundStatus")))).append("）");
            }
            String createdAt = str(a.get("createdAt"));
            if (!createdAt.isBlank()) {
                sb.append(" | 申请时间 ").append(shortTime(createdAt));
            }
            sb.append("\n");
        }
        sb.append("如申请处于“待审核”，请耐心等待客服处理；审核通过后系统才会发起退款。");
        return sb.toString().trim();
    }

    private Map<String, Object> pickOrderForLogistics(List<Map<String, Object>> orders) {
        String[] priority = {"SHIPPED", "COMPLETED", "REFUNDING", "REFUNDED"};
        for (String status : priority) {
            for (Map<String, Object> o : orders) {
                if (status.equals(str(o.get("status")))) {
                    return o;
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ RAG synthesis

    public static String synthesize(String question, String rawContext) {
        List<Entry> entries = parseEntries(rawContext);
        if (entries.isEmpty()) {
            return NO_ANSWER;
        }
        Set<String> qTokens = new HashSet<>(LocalEmbeddingModel.tokenize(question == null ? "" : question));
        boolean askOld = question != null && question.matches(".*(2024|2025年|以前|之前|旧版|旧政策|历史|原来|过去的).*");
        double[] overlaps = new double[entries.size()];
        double best = 0;
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            String docText = nvl(e.title()) + " " + nvl(e.section()) + " " + nvl(e.content());
            double overlap = overlapScore(qTokens, LocalEmbeddingModel.tokenize(docText), 1.0);
            double titleBoost = overlapScore(qTokens, LocalEmbeddingModel.tokenize(nvl(e.title()) + " " + nvl(e.section())), 1.5);
            overlaps[i] = overlap + titleBoost;
            best = Math.max(best, overlaps[i]);
        }
        if (best <= 0) {
            return NO_ANSWER;
        }
        List<Integer> candidates = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            if (overlaps[i] >= best * 0.85) {
                candidates.add(i);
            }
        }
        int chosen = candidates.get(0);
        LocalDate chosenDate = parseDate(entries.get(chosen).effective());
        boolean conflict = false;
        for (int idx : candidates) {
            Entry e = entries.get(idx);
            if (notBlank(e.effective()) && !e.effective().equals(entries.get(chosen).effective())) {
                conflict = true;
            }
            LocalDate d = parseDate(e.effective());
            if (d == null) {
                continue;
            }
            if (askOld) {
                if (chosenDate == null || d.isBefore(chosenDate)) {
                    chosen = idx;
                    chosenDate = d;
                }
            } else if (chosenDate == null || d.isAfter(chosenDate)) {
                chosen = idx;
                chosenDate = d;
            }
        }
        Entry top = entries.get(chosen);
        StringBuilder sb = new StringBuilder("根据《").append(top.title()).append("》");
        boolean hasVersion = notBlank(top.version()) && !"-".equals(top.version());
        boolean hasDate = parseDate(top.effective()) != null;
        if (hasVersion || hasDate) {
            sb.append("（");
            if (hasVersion) {
                sb.append(top.version());
            }
            if (hasVersion && hasDate) {
                sb.append("，");
            }
            if (hasDate) {
                sb.append(top.effective()).append(" 生效");
            }
            sb.append("）");
        }
        if (notBlank(top.section())) {
            sb.append("中「").append(top.section()).append("」部分");
        }
        sb.append("：\n").append(condense(top.content(), 240));
        if (conflict) {
            if (askOld) {
                sb.append("\n（说明：知识库中存在其他版本，以上为 ").append(top.effective()).append(" 生效的历史版本内容，请留意版本差异。）");
            } else {
                sb.append("\n（说明：该政策存在多个版本，本回答以 ").append(top.effective()).append(" 生效的最新版本为准。）");
            }
        }
        return sb.toString();
    }

    public static String synthesizeFromHits(List<Map<String, Object>> hits, String question) {
        if (hits == null || hits.isEmpty()) {
            return NO_ANSWER;
        }
        StringBuilder ctx = new StringBuilder();
        int i = 1;
        for (Map<String, Object> h : hits) {
            ctx.append("[").append(i++).append("] documentId=").append(str(h.get("documentId")))
                    .append(" | title=").append(str(h.get("title")))
                    .append(" | section=").append(str(h.get("section")))
                    .append(" | version=").append(str(h.get("version")))
                    .append(" | effective=").append(str(h.get("effectiveAt"))).append("\n")
                    .append(str(h.get("content"))).append("\n");
        }
        return synthesize(question, ctx.toString());
    }

    private static double overlapScore(Set<String> qTokens, List<String> docTokens, double boost) {
        Set<String> seen = new HashSet<>();
        double score = 0;
        for (String t : docTokens) {
            if (qTokens.contains(t) && seen.add(t)) {
                double w = t.startsWith("b:") || t.startsWith("w:") ? 1.0 : 0.35;
                score += w * boost;
            }
        }
        return score;
    }

    static List<Entry> parseEntries(String block) {
        List<Entry> entries = new ArrayList<>();
        if (block == null || block.isBlank()) {
            return entries;
        }
        String[] fields = new String[5];
        StringBuilder content = null;
        for (String line : block.split("\\R")) {
            String trimmed = line.trim();
            if (trimmed.matches("^\\[\\d+].*title=.*")) {
                if (content != null) {
                    entries.add(new Entry(fields[0], fields[1], fields[2], fields[3], fields[4], content.toString().trim()));
                }
                fields = new String[5];
                content = new StringBuilder();
                String rest = trimmed.replaceFirst("^\\[\\d+]\\s*", "");
                for (String part : rest.split("\\|")) {
                    int eq = part.indexOf('=');
                    if (eq <= 0) {
                        continue;
                    }
                    String key = part.substring(0, eq).trim();
                    String value = part.substring(eq + 1).trim();
                    switch (key) {
                        case "documentId" -> fields[0] = value;
                        case "title" -> fields[1] = value;
                        case "section" -> fields[2] = value;
                        case "version" -> fields[3] = value;
                        case "effective" -> fields[4] = value;
                        default -> {
                        }
                    }
                }
            } else if (content != null) {
                if (content.length() > 0) {
                    content.append('\n');
                }
                content.append(line);
            }
        }
        if (content != null) {
            entries.add(new Entry(fields[0], fields[1], fields[2], fields[3], fields[4], content.toString().trim()));
        }
        return entries;
    }

    static String condense(String content, int max) {
        if (content == null) {
            return "";
        }
        String norm = content.replaceAll("\\R+", " ").replaceAll("[ \\t]+", " ").trim();
        if (norm.length() <= max) {
            return norm;
        }
        String[] parts = norm.split("(?<=[。！？；])");
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() + p.length() > max) {
                break;
            }
            sb.append(p);
            if (sb.length() >= max * 0.55) {
                break;
            }
        }
        if (sb.length() == 0) {
            return norm.substring(0, max - 1) + "…";
        }
        return sb.toString().trim();
    }

    // ------------------------------------------------------------------ message helpers

    private ChatResponse finish(String text, int promptTokens) {
        String safe = text == null ? "" : text;
        return textResponse(safe, promptTokens, estimateTokens(safe));
    }

    private ChatResponse textResponse(String text, int promptTokens, int completionTokens) {
        AssistantMessage message = new AssistantMessage(text);
        ChatGenerationMetadata metadata = ChatGenerationMetadata.builder().finishReason("STOP").build();
        ChatResponseMetadata responseMetadata = ChatResponseMetadata.builder()
                .id(UUID.randomUUID().toString())
                .model("local-rule-model")
                .usage(new DefaultUsage(promptTokens, completionTokens))
                .build();
        return new ChatResponse(List.of(new Generation(message, metadata)), responseMetadata);
    }

    private ChatResponse toolCall(String name, Map<String, Object> args, int promptTokens) {
        String id = "call_" + UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        AssistantMessage.ToolCall toolCall = new AssistantMessage.ToolCall(id, "function", name, JsonUtils.toJson(args));
        AssistantMessage message = AssistantMessage.builder()
                .content("")
                .properties(Map.of())
                .toolCalls(List.of(toolCall))
                .build();
        ChatGenerationMetadata metadata = ChatGenerationMetadata.builder().finishReason("TOOL_CALLS").build();
        ChatResponseMetadata responseMetadata = ChatResponseMetadata.builder()
                .id(UUID.randomUUID().toString())
                .model("local-rule-model")
                .usage(new DefaultUsage(promptTokens, estimateTokens(JsonUtils.toJson(args)) + 8))
                .build();
        return new ChatResponse(List.of(new Generation(message, metadata)), responseMetadata);
    }

    private static Map<String, Object> args(String key, Object value) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put(key, value);
        return map;
    }

    private static String joinSystem(List<Message> messages) {
        StringBuilder sb = new StringBuilder();
        for (Message m : messages) {
            if (m instanceof SystemMessage) {
                if (m.getText() != null) {
                    sb.append(m.getText()).append('\n');
                }
            }
        }
        return sb.toString();
    }

    private static String findLastUserText(List<Message> messages) {
        for (int i = messages.size() - 1; i >= 0; i--) {
            Message m = messages.get(i);
            if (m instanceof UserMessage && m.getText() != null) {
                return m.getText();
            }
        }
        return "";
    }

    private static Set<String> availableTools(Prompt prompt) {
        Set<String> names = new HashSet<>();
        if (prompt.getOptions() instanceof ToolCallingChatOptions options) {
            List<ToolCallback> callbacks = options.getToolCallbacks();
            if (callbacks != null) {
                for (ToolCallback cb : callbacks) {
                    if (cb.getToolDefinition() != null && cb.getToolDefinition().name() != null) {
                        names.add(cb.getToolDefinition().name());
                    }
                }
            }
        }
        return names;
    }

    /**
     * Collects tool calls and matching tool responses that happened AFTER the last user message
     * (i.e. within the current agent round).
     */
    private static List<Executed> collectExecuted(List<Message> messages) {
        int lastUser = -1;
        for (int i = messages.size() - 1; i >= 0; i--) {
            if (messages.get(i).getMessageType() == MessageType.USER) {
                lastUser = i;
                break;
            }
        }
        Map<String, AssistantMessage.ToolCall> callsById = new LinkedHashMap<>();
        List<Executed> executed = new ArrayList<>();
        for (int i = lastUser + 1; i < messages.size(); i++) {
            Message m = messages.get(i);
            if (m instanceof AssistantMessage am && am.getToolCalls() != null && !am.getToolCalls().isEmpty()) {
                for (AssistantMessage.ToolCall tc : am.getToolCalls()) {
                    callsById.put(tc.id(), tc);
                }
            } else if (m instanceof ToolResponseMessage trm) {
                for (ToolResponseMessage.ToolResponse resp : trm.getResponses()) {
                    AssistantMessage.ToolCall call = callsById.get(resp.id());
                    if (call == null) {
                        call = new AssistantMessage.ToolCall(resp.id(), "function", resp.name(), "{}");
                    }
                    executed.add(new Executed(call, resp.responseData()));
                }
            }
        }
        return executed;
    }

    private static String extractTag(String text, String tag) {
        if (text == null) {
            return null;
        }
        int start = text.indexOf("[" + tag + "]");
        if (start < 0) {
            return null;
        }
        start += tag.length() + 2;
        int end = text.indexOf("[/" + tag + "]", start);
        if (end < 0) {
            return null;
        }
        return text.substring(start, end).trim();
    }

    private static String extractBlock(String text, String open, String close) {
        if (text == null) {
            return "";
        }
        int start = text.indexOf(open);
        if (start < 0) {
            return "";
        }
        start += open.length();
        int end = text.indexOf(close, start);
        if (end < 0) {
            return "";
        }
        return text.substring(start, end).trim();
    }

    private static Map<String, Object> parseMapOrNull(String json) {
        if (json == null) {
            return null;
        }
        String trimmed = json.trim();
        if (trimmed.isEmpty() || "null".equalsIgnoreCase(trimmed)) {
            return null;
        }
        try {
            Map<String, Object> map = JsonUtils.toMap(trimmed);
            return map == null || map.isEmpty() ? null : map;
        } catch (Exception e) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object o) {
        return o instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> asList(Object o) {
        if (o instanceof List<?> list) {
            List<Map<String, Object>> out = new ArrayList<>();
            for (Object item : list) {
                if (item instanceof Map<?, ?> m) {
                    out.add((Map<String, Object>) m);
                }
            }
            return out;
        }
        return List.of();
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o);
    }

    private static String intStr(Object o) {
        if (o instanceof Number n) {
            return String.valueOf(n.intValue());
        }
        return str(o);
    }

    private static String money(Object o) {
        if (o == null) {
            return "0.00";
        }
        try {
            return new java.math.BigDecimal(String.valueOf(o)).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        } catch (Exception e) {
            return String.valueOf(o);
        }
    }

    private static String shortTime(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        String v = value.replace('T', ' ');
        return v.length() > 16 ? v.substring(0, 16) : v;
    }

    private static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return "";
        }
        String p = phone.trim();
        return p.length() >= 7 ? p.substring(0, 3) + "****" + p.substring(p.length() - 4) : "****";
    }

    private static LocalDate parseDate(String value) {
        if (value == null || value.isBlank() || "-".equals(value.trim())) {
            return null;
        }
        String v = value.trim();
        if (v.length() > 10) {
            v = v.substring(0, 10);
        }
        try {
            return LocalDate.parse(v);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    private static String defaultIfBlank(String value, String fallback) {
        return value == null || value.isBlank() ? (fallback == null ? "" : fallback) : value;
    }

    private static boolean notBlank(String value) {
        return value != null && !value.isBlank();
    }

    private static String nvl(String value) {
        return value == null ? "" : value;
    }

    private static String truncate(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max) + "…";
    }

    private static int estimateTokens(String text) {
        if (text == null || text.isEmpty()) {
            return 0;
        }
        return Math.max(1, (int) Math.ceil(text.length() / 2.2));
    }
}
