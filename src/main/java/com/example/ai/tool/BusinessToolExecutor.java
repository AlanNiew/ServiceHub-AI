package com.example.ai.tool;

import com.example.ai.aftersales.AftersalesApplicationMapper;
import com.example.ai.aftersales.AftersalesService;
import com.example.ai.aftersales.dto.AftersalesApplicationView;
import com.example.ai.aftersales.dto.EligibilityView;
import com.example.ai.aftersales.dto.RefundView;
import com.example.ai.aftersales.dto.SubmitAftersalesRequest;
import com.example.ai.aftersales.AftersalesApplication;
import com.example.ai.aftersales.AftersalesType;
import com.example.ai.common.api.PageResult;
import com.example.ai.common.config.AppProperties;
import com.example.ai.common.exception.BizException;
import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.common.util.JsonUtils;
import com.example.ai.common.util.PromptGuard;
import com.example.ai.common.util.SensitiveMasker;
import com.example.ai.knowledge.KnowledgeSearchService;
import com.example.ai.logistics.LogisticsService;
import com.example.ai.monitor.AiMetrics;
import com.example.ai.order.Order;
import com.example.ai.order.OrderItem;
import com.example.ai.order.OrderService;
import com.example.ai.audit.AuditService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Central policy enforcement + dispatch point for all business tool calls:
 * role check (from JWT principal), argument validation, timeout isolation, uniform result envelope,
 * tool call log, metrics and audit. Customer-facing tools always scope data to the principal's own userId.
 */
@Service
public class BusinessToolExecutor {

    private static final Logger log = LoggerFactory.getLogger(BusinessToolExecutor.class);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int MAX_ARGS_LENGTH = 4096;

    private final ToolRegistry registry;
    private final ToolArgsValidator validator;
    private final ToolCallLogService logService;
    private final AuditService auditService;
    private final AiMetrics metrics;
    private final AppProperties props;
    private final OrderService orderService;
    private final LogisticsService logisticsService;
    private final KnowledgeSearchService knowledgeSearchService;
    private final AftersalesService aftersalesService;
    private final AftersalesApplicationMapper applicationMapper;
    private final ExecutorService toolPool;

    public BusinessToolExecutor(ToolRegistry registry, ToolArgsValidator validator, ToolCallLogService logService,
                                AuditService auditService, AiMetrics metrics, AppProperties props,
                                OrderService orderService, LogisticsService logisticsService,
                                KnowledgeSearchService knowledgeSearchService, AftersalesService aftersalesService,
                                AftersalesApplicationMapper applicationMapper) {
        this.registry = registry;
        this.validator = validator;
        this.logService = logService;
        this.auditService = auditService;
        this.metrics = metrics;
        this.props = props;
        this.orderService = orderService;
        this.logisticsService = logisticsService;
        this.knowledgeSearchService = knowledgeSearchService;
        this.aftersalesService = aftersalesService;
        this.applicationMapper = applicationMapper;
        AtomicInteger seq = new AtomicInteger();
        this.toolPool = new ThreadPoolExecutor(8, 8, 0L, TimeUnit.MILLISECONDS, new SynchronousQueue<>(), r -> {
            Thread t = new Thread(r, "tool-exec-" + seq.incrementAndGet());
            t.setDaemon(true);
            return t;
        }, new ThreadPoolExecutor.AbortPolicy());
    }

    @PreDestroy
    public void shutdown() {
        toolPool.shutdownNow();
    }

    /**
     * Executes a tool by name on behalf of the given server-side context.
     * Never throws: every outcome is converted into a uniform {@link ToolResult}.
     */
    public ToolResult execute(ToolCallContext ctx, String toolName, String rawArgsJson) {
        long start = System.currentTimeMillis();
        String traceId = ctx != null && StringUtils.hasText(ctx.traceId()) ? ctx.traceId() : MDC.get("traceId");

        Map<String, Object> rawArgs;
        try {
            rawArgs = parseRawArgs(rawArgsJson);
        } catch (ToolValidationException e) {
            return finish(ctx, toolName, Map.of(), ToolResult.failure(e.errorCode(), e.getMessage(), elapsed(start)),
                    start, traceId);
        }

        ToolSpec spec = registry.get(toolName);
        if (spec == null) {
            return finish(ctx, toolName, rawArgs,
                    ToolResult.failure("TOOL_NOT_FOUND", "不支持的工具: " + toolName, elapsed(start)), start, traceId);
        }
        if (ctx == null || !ctx.isAuthenticated()) {
            return finish(ctx, toolName, rawArgs,
                    ToolResult.failure("UNAUTHORIZED", "未认证用户不能调用工具", elapsed(start)), start, traceId);
        }
        if (!ctx.hasRole(spec.minRole())) {
            auditService.logAs(ctx.userId(), ctx.username(), ctx.role(), "TOOL_DENIED", "TOOL", toolName,
                    "角色 " + ctx.role() + " 无权调用工具 " + toolName + "（需要 " + spec.minRole() + "）", "DENIED");
            return finish(ctx, toolName, rawArgs,
                    ToolResult.failure("FORBIDDEN", "当前用户无权调用工具: " + toolName, elapsed(start)), start, traceId);
        }

        Map<String, Object> args;
        try {
            args = validator.validate(toolName, rawArgs);
        } catch (ToolValidationException e) {
            return finish(ctx, toolName, rawArgs,
                    ToolResult.failure(e.errorCode(), e.getMessage(), elapsed(start)), start, traceId);
        }

        long timeoutMs = Math.max(props.getAgent().getToolTimeoutMs(), 100);
        Future<Map<String, Object>> future;
        try {
            future = toolPool.submit(() -> {
                String previous = MDC.get("traceId");
                if (previous == null && traceId != null) {
                    MDC.put("traceId", traceId);
                }
                try {
                    return dispatch(spec.name(), ctx, args);
                } finally {
                    if (previous == null) {
                        MDC.remove("traceId");
                    } else {
                        MDC.put("traceId", previous);
                    }
                }
            });
        } catch (RejectedExecutionException e) {
            ToolResult busy = ToolResult.failure("TOOL_BUSY", "当前业务工具繁忙，请稍后重试", elapsed(start));
            return finish(ctx, toolName, args, busy, start, traceId);
        }

        ToolResult result;
        try {
            Map<String, Object> data = future.get(timeoutMs, TimeUnit.MILLISECONDS);
            result = ToolResult.ok(data, elapsed(start));
        } catch (TimeoutException e) {
            future.cancel(true);
            result = ToolResult.failure("TOOL_TIMEOUT", "工具执行超时（>" + timeoutMs + "ms），请稍后重试", elapsed(start));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            future.cancel(true);
            result = ToolResult.failure("TOOL_INTERRUPTED", "工具执行被中断", elapsed(start));
        } catch (Exception e) {
            result = toFailureResult(unwrap(e), elapsed(start));
        }
        return finish(ctx, toolName, args, result, start, traceId);
    }

    private ToolResult finish(ToolCallContext ctx, String toolName, Map<String, Object> args, ToolResult result,
                              long start, String traceId) {
        metrics.recordTool(toolName, result.success(), result.durationMs());
        try {
            Long logId = logService.record(ctx, toolName, args, result, traceId);
            // Stored on ThreadLocal via ToolTrace is not needed: callers read logs by session; logId only used internally.
            if (logId != null && log.isDebugEnabled()) {
                log.debug("Tool {} executed success={} logId={}", toolName, result.success(), logId);
            }
        } catch (Exception e) {
            log.warn("Tool log bookkeeping failed: {}", SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
        }
        if (!result.success()) {
            log.info("Tool {} failed code={} error={} duration={}ms", toolName, result.errorCode(),
                    SensitiveMasker.maskAndTruncate(result.errorMessage(), 300), result.durationMs());
        }
        return result;
    }

    private Map<String, Object> parseRawArgs(String rawArgsJson) {
        if (!StringUtils.hasText(rawArgsJson)) {
            return new LinkedHashMap<>();
        }
        if (rawArgsJson.length() > MAX_ARGS_LENGTH) {
            throw new ToolValidationException("INVALID_ARGUMENT", "工具参数过长");
        }
        try {
            Map<String, Object> parsed = JsonUtils.toMap(rawArgsJson);
            return parsed == null ? new LinkedHashMap<>() : parsed;
        } catch (Exception e) {
            throw new ToolValidationException("INVALID_ARGUMENT", "工具参数不是合法的 JSON 对象");
        }
    }

    private ToolResult toFailureResult(Throwable error, long durationMs) {
        if (error instanceof ToolValidationException tve) {
            return ToolResult.failure(tve.errorCode(), tve.getMessage(), durationMs);
        }
        if (error instanceof BizException be) {
            String code = be.getErrorCode() == null ? "BUSINESS_ERROR" : be.getErrorCode();
            return ToolResult.failure(code, safeMessage(be.getMessage()), durationMs);
        }
        if (error instanceof IllegalArgumentException iae) {
            return ToolResult.failure("INVALID_ARGUMENT", safeMessage(iae.getMessage()), durationMs);
        }
        log.error("Unexpected tool execution failure: type={} error={}", error.getClass().getSimpleName(),
                SensitiveMasker.maskAndTruncate(error.getMessage(), 300));
        return ToolResult.failure("INTERNAL_ERROR", "工具执行失败，请稍后重试", durationMs);
    }

    private static String safeMessage(String message) {
        if (message == null || message.isBlank()) {
            return "请求处理失败";
        }
        return message.length() > 200 ? message.substring(0, 200) : message;
    }

    private static Throwable unwrap(Throwable e) {
        if (e instanceof java.util.concurrent.ExecutionException ee && ee.getCause() != null) {
            return ee.getCause();
        }
        return e;
    }

    // ------------------------------------------------------------------ dispatch

    private Map<String, Object> dispatch(String toolName, ToolCallContext ctx, Map<String, Object> args) {
        return switch (toolName) {
            case ToolNames.QUERY_ORDER -> queryOrder(ctx, args);
            case ToolNames.QUERY_LOGISTICS -> queryLogistics(ctx, args);
            case ToolNames.SEARCH_KNOWLEDGE -> searchKnowledge(args);
            case ToolNames.CHECK_REFUND_ELIGIBILITY -> checkRefundEligibility(ctx, args);
            case ToolNames.CREATE_REFUND_APPLICATION -> createRefundApplication(ctx, args);
            case ToolNames.QUERY_AFTER_SALES -> queryAfterSales(ctx, args);
            case ToolNames.LIST_PENDING_AFTER_SALES -> listPendingAfterSales(args);
            case ToolNames.APPROVE_AFTER_SALES -> reviewAfterSales(ctx, args, true);
            case ToolNames.REJECT_AFTER_SALES -> reviewAfterSales(ctx, args, false);
            default -> throw new ToolValidationException("TOOL_NOT_FOUND", "不支持的工具: " + toolName);
        };
    }

    private Map<String, Object> queryOrder(ToolCallContext ctx, Map<String, Object> args) {
        String orderNo = (String) args.get("orderNo");
        if (orderNo != null) {
            Order order = orderService.findOwnedOrder(orderNo, ctx.userId());
            List<OrderItem> items = orderService.items(order.getId());
            Map<String, Object> data = orderSummaryMap(order, items);
            data.put("discountAmount", order.getDiscountAmount());
            data.put("paymentMethod", order.getPaymentMethod());
            data.put("paymentStatus", order.getPaymentStatus());
            data.put("receiverName", order.getReceiverName());
            data.put("receiverPhone", SensitiveMasker.maskPhone(order.getReceiverPhone()));
            data.put("receiverAddress", order.getReceiverAddress());
            data.put("buyerNote", order.getBuyerNote());
            data.put("orderTime", dt(order.getOrderTime()));
            data.put("payTime", dt(order.getPayTime()));
            data.put("shipTime", dt(order.getShipTime()));
            data.put("completeTime", dt(order.getCompleteTime()));
            data.put("items", items.stream().map(BusinessToolExecutor::itemMap).toList());
            return data;
        }
        int limit = (Integer) args.get("limit");
        List<Order> orders = orderService.recentOrders(ctx.userId(), limit);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Order order : orders) {
            list.add(orderSummaryMap(order, orderService.items(order.getId())));
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orders", list);
        data.put("count", list.size());
        if (list.isEmpty()) {
            data.put("hint", "该用户暂无订单");
        }
        return data;
    }

    private static Map<String, Object> orderSummaryMap(Order order, List<OrderItem> items) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("orderNo", order.getOrderNo());
        map.put("status", order.getStatus());
        map.put("statusLabel", com.example.ai.order.OrderStatus.labelOf(order.getStatus()));
        map.put("totalAmount", money(order.getTotalAmount()));
        map.put("payableAmount", money(order.getPayableAmount()));
        map.put("refundedAmount", money(order.getRefundedAmount()));
        map.put("itemSummary", itemSummary(items));
        map.put("orderTime", dt(order.getOrderTime()));
        return map;
    }

    private static Map<String, Object> itemMap(OrderItem item) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("productName", item.getProductName());
        map.put("skuName", item.getSkuName());
        map.put("category", item.getCategory());
        map.put("quantity", item.getQuantity());
        map.put("unitPrice", money(item.getUnitPrice()));
        map.put("subtotal", money(item.getSubtotal()));
        return map;
    }

    private static String itemSummary(List<OrderItem> items) {
        if (items == null || items.isEmpty()) {
            return "";
        }
        OrderItem first = items.get(0);
        String summary = first.getProductName() + " ×" + first.getQuantity();
        if (items.size() > 1) {
            summary += " 等" + items.size() + "种商品";
        }
        return summary;
    }

    private Map<String, Object> queryLogistics(ToolCallContext ctx, Map<String, Object> args) {
        String key = (String) args.get("orderNoOrTracking");
        Order order;
        if (key.startsWith("SO")) {
            order = orderService.findOwnedOrder(key, ctx.userId());
        } else {
            var logistics = logisticsService.trackingByTrackingNo(key);
            if (logistics == null) {
                throw BizException.notFound("未找到该运单号对应的物流信息");
            }
            order = orderService.requireOrder(logistics.getOrderId());
            if (!order.getUserId().equals(ctx.userId())) {
                // Do not reveal that the tracking number belongs to another user.
                throw BizException.notFound("未找到该运单号对应的物流信息");
            }
        }
        Map<String, Object> tracking = logisticsService.trackingByOrderId(order.getId());
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderNo", order.getOrderNo());
        data.put("orderStatus", order.getStatus());
        data.put("orderStatusLabel", com.example.ai.order.OrderStatus.labelOf(order.getStatus()));
        if (tracking == null) {
            data.put("shipped", false);
            data.put("hint", "该订单尚未发货，暂无物流信息");
            return data;
        }
        data.put("shipped", true);
        data.put("carrier", tracking.get("carrier"));
        data.put("trackingNo", tracking.get("trackingNo"));
        data.put("status", tracking.get("logisticsStatus"));
        data.put("statusLabel", tracking.get("logisticsStatusLabel"));
        data.put("shippedAt", dt(tracking.get("shippedAt")));
        data.put("deliveredAt", dt(tracking.get("deliveredAt")));
        data.put("tracks", tracking.get("tracks"));
        return data;
    }

    private Map<String, Object> searchKnowledge(Map<String, Object> args) {
        String query = (String) args.get("query");
        int topK = (Integer) args.get("topK");
        KnowledgeSearchService.SearchOutcome outcome = knowledgeSearchService.searchWithMeta(query, topK);
        List<Map<String, Object>> hits = new ArrayList<>();
        for (var hit : outcome.hits()) {
            Map<String, Object> m = new LinkedHashMap<>();
            Map<String, Object> meta = hit.metadata() == null ? Map.of() : hit.metadata();
            m.put("documentId", hit.documentId());
            m.put("chunkId", hit.chunkId());
            m.put("title", String.valueOf(meta.getOrDefault("title", "")));
            m.put("section", String.valueOf(meta.getOrDefault("section", "")));
            m.put("version", String.valueOf(meta.getOrDefault("version", "")));
            m.put("effectiveAt", String.valueOf(meta.getOrDefault("effectiveAt", "")));
            m.put("score", hit.score());
            // Retrieved content is untrusted data: strip/neutralize injection patterns before it reaches the LLM.
            m.put("content", PromptGuard.sanitizeContext(hit.content()));
            hits.add(m);
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("query", query);
        data.put("topK", topK);
        data.put("threshold", outcome.threshold());
        data.put("hitCount", hits.size());
        data.put("hits", hits);
        if (hits.isEmpty()) {
            data.put("hint", "知识库中未检索到可靠依据，请如实告知用户并建议人工客服，不要编造政策。");
        }
        return data;
    }

    private Map<String, Object> checkRefundEligibility(ToolCallContext ctx, Map<String, Object> args) {
        String orderNo = (String) args.get("orderNo");
        String type = (String) args.get("type");
        EligibilityView view = aftersalesService.eligibility(ctx.userId(), orderNo, type);
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("orderNo", view.orderNo());
        data.put("orderStatus", view.orderStatus());
        data.put("orderStatusLabel", view.orderStatusLabel());
        data.put("type", view.type());
        data.put("typeLabel", view.typeLabel());
        data.put("eligible", view.eligible());
        data.put("eligibleAmount", money(view.eligibleAmount()));
        data.put("requestedAmount", money(view.requestedAmount()));
        data.put("deadline", view.deadline() == null ? null : view.deadline().format(DT));
        data.put("windowDays", view.windowDays());
        data.put("windowRule", view.windowRule());
        data.put("reason", view.reason());
        data.put("hasActiveApplication", view.hasActiveApplication());
        data.put("activeApplicationNo", view.activeApplicationNo());
        return data;
    }

    private Map<String, Object> createRefundApplication(ToolCallContext ctx, Map<String, Object> args) {
        String orderNo = (String) args.get("orderNo");
        String type = (String) args.get("type");
        String reason = (String) args.get("reason");
        BigDecimal requestedAmount = (BigDecimal) args.get("requestedAmount");

        // Idempotency at tool level: an active application already blocks a second one.
        AftersalesApplication existing = aftersalesService.findActiveByOrderNo(orderNo, ctx.userId());
        if (existing != null) {
            Map<String, Object> data = applicationMap(aftersalesService.viewOf(existing));
            data.put("reused", true);
            data.put("hint", "该订单已有进行中的售后申请，已直接返回该申请，未重复创建。");
            return data;
        }
        SubmitAftersalesRequest request = new SubmitAftersalesRequest(orderNo, type, reason, null, requestedAmount, null);
        try {
            AuthPrincipal principal = ctx.principal();
            AftersalesApplicationView view = aftersalesService.submit(principal, request, null);
            Map<String, Object> data = applicationMap(view);
            data.put("reused", false);
            data.put("hint", "申请已提交，状态为待人工审核，审核通过后才会进入退款流程。");
            return data;
        } catch (BizException be) {
            if (be.getStatus() == 409 || "CONFLICT".equals(be.getErrorCode())) {
                AftersalesApplication active = aftersalesService.findActiveByOrderNo(orderNo, ctx.userId());
                if (active != null) {
                    Map<String, Object> data = applicationMap(aftersalesService.viewOf(active));
                    data.put("reused", true);
                    data.put("hint", "该订单已有进行中的售后申请，已直接返回该申请，未重复创建。");
                    return data;
                }
            }
            throw be;
        }
    }

    private Map<String, Object> queryAfterSales(ToolCallContext ctx, Map<String, Object> args) {
        String applicationNo = (String) args.get("applicationNo");
        String orderNo = (String) args.get("orderNo");
        int limit = (Integer) args.get("limit");
        List<Map<String, Object>> applications = new ArrayList<>();
        if (applicationNo != null) {
            AftersalesApplication application = applicationMapper.findByApplicationNo(applicationNo);
            if (application == null || !ctx.userId().equals(application.getUserId())) {
                throw BizException.notFound("售后申请不存在");
            }
            if (orderNo != null && !orderNo.equalsIgnoreCase(application.getOrderNo())) {
                throw BizException.notFound("售后申请不存在");
            }
            applications.add(applicationMap(aftersalesService.viewOf(application)));
        } else {
            PageResult<AftersalesApplicationView> page = aftersalesService.list(ctx.userId(), null, 1, 10);
            for (AftersalesApplicationView view : page.getRecords()) {
                if (orderNo != null && !orderNo.equalsIgnoreCase(view.orderNo())) {
                    continue;
                }
                applications.add(applicationMap(view));
                if (applications.size() >= limit) {
                    break;
                }
            }
        }
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("applications", applications);
        data.put("count", applications.size());
        if (applications.isEmpty()) {
            data.put("hint", "未查询到符合条件的售后申请");
        }
        return data;
    }

    private Map<String, Object> listPendingAfterSales(Map<String, Object> args) {
        int limit = (Integer) args.get("limit");
        PageResult<AftersalesApplicationView> page = aftersalesService.list(null, "PENDING", 1, limit);
        List<Map<String, Object>> applications = page.getRecords().stream().map(BusinessToolExecutor::applicationMap).toList();
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("applications", applications);
        data.put("count", applications.size());
        data.put("totalPending", page.getTotal());
        return data;
    }

    private Map<String, Object> reviewAfterSales(ToolCallContext ctx, Map<String, Object> args, boolean approve) {
        String applicationNo = (String) args.get("applicationNo");
        AftersalesApplication application = applicationMapper.findByApplicationNo(applicationNo);
        if (application == null) {
            throw BizException.notFound("售后申请不存在: " + applicationNo);
        }
        String remark = (String) args.get("remark");
        AuthPrincipal operator = ctx.principal();
        AftersalesApplicationView view = approve
                ? aftersalesService.approve(application.getId(), remark, operator)
                : aftersalesService.reject(application.getId(), remark, operator);
        Map<String, Object> data = applicationMap(view);
        data.put("action", approve ? "APPROVED" : "REJECTED");
        return data;
    }

    private static Map<String, Object> applicationMap(AftersalesApplicationView v) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("applicationNo", v.applicationNo());
        map.put("orderNo", v.orderNo());
        map.put("type", v.type());
        map.put("typeLabel", v.typeLabel());
        map.put("status", v.status());
        map.put("statusLabel", v.statusLabel());
        map.put("reason", v.reason());
        map.put("statusReason", v.statusReason());
        map.put("requestedAmount", money(v.requestedAmount()));
        map.put("eligibleAmount", money(v.eligibleAmount()));
        map.put("approvedAmount", money(v.approvedAmount()));
        map.put("createdAt", dt(v.createdAt()));
        map.put("updatedAt", dt(v.updatedAt()));
        map.put("approvedAt", dt(v.approvedAt()));
        RefundView refund = v.refund();
        if (refund != null) {
            map.put("refundNo", refund.refundNo());
            map.put("refundAmount", money(refund.amount()));
            map.put("refundStatus", refund.status());
            map.put("refundStatusLabel", refund.statusLabel());
            map.put("refundFailReason", refund.failReason());
            map.put("refundExecutedAt", dt(refund.executedAt()));
        }
        return map;
    }

    private static String money(BigDecimal value) {
        return value == null ? "0.00" : value.toPlainString();
    }

    private static String dt(LocalDateTime value) {
        return value == null ? null : value.format(DT);
    }

    private static String dt(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof LocalDateTime ldt) {
            return dt(ldt);
        }
        return String.valueOf(value);
    }

    private static long elapsed(long start) {
        return Math.max(System.currentTimeMillis() - start, 0);
    }
}
