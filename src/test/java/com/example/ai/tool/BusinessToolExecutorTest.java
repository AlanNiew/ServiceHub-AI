package com.example.ai.tool;

import com.example.ai.aftersales.AftersalesApplicationMapper;
import com.example.ai.aftersales.AftersalesService;
import com.example.ai.audit.AuditService;
import com.example.ai.common.config.AppProperties;
import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.knowledge.KnowledgeSearchService;
import com.example.ai.logistics.LogisticsService;
import com.example.ai.monitor.AiMetrics;
import com.example.ai.order.Order;
import com.example.ai.order.OrderService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BusinessToolExecutorTest {

    private ToolCallLogService toolCallLogService;
    private AuditService auditService;
    private AiMetrics metrics;
    private AppProperties properties;
    private OrderService orderService;
    private BusinessToolExecutor executor;

    @BeforeEach
    void setUp() {
        toolCallLogService = mock(ToolCallLogService.class);
        auditService = mock(AuditService.class);
        metrics = mock(AiMetrics.class);
        properties = new AppProperties();
        orderService = mock(OrderService.class);
        executor = new BusinessToolExecutor(new ToolRegistry(), new ToolArgsValidator(), toolCallLogService,
                auditService, metrics, properties, orderService, mock(LogisticsService.class),
                mock(KnowledgeSearchService.class), mock(AftersalesService.class),
                mock(AftersalesApplicationMapper.class));
    }

    @Test
    void customerOrderToolUsesAuthenticatedPrincipalId() {
        Order order = Order.builder().id(91L).orderNo("SO12345678").status("PAID")
                .totalAmount(new BigDecimal("100.00")).payableAmount(new BigDecimal("100.00"))
                .orderTime(LocalDateTime.now()).build();
        when(orderService.findOwnedOrder("SO12345678", 42L)).thenReturn(order);
        when(orderService.items(91L)).thenReturn(List.of());
        ToolCallContext context = ToolCallContext.of(
                new AuthPrincipal(42L, "alice", "Alice", "CUSTOMER"), 7L, "trace-test");

        ToolResult result = executor.execute(context, ToolNames.QUERY_ORDER, "{\"orderNo\":\"SO12345678\"}");

        assertTrue(result.success());
        verify(orderService).findOwnedOrder("SO12345678", 42L);
    }

    @Test
    void customerCannotCallStaffApprovalTool() {
        ToolCallContext context = ToolCallContext.of(
                new AuthPrincipal(42L, "alice", "Alice", "CUSTOMER"), 7L, "trace-test");

        ToolResult result = executor.execute(context, ToolNames.LIST_PENDING_AFTER_SALES, "{}");

        assertFalse(result.success());
        assertEquals("FORBIDDEN", result.errorCode());
        verify(auditService).logAs(42L, "alice", "CUSTOMER", "TOOL_DENIED", "TOOL",
                ToolNames.LIST_PENDING_AFTER_SALES, "角色 CUSTOMER 无权调用工具 listPendingAfterSales（需要 AGENT）", "DENIED");
    }

    @Test
    void invalidOrderNumberIsRejectedBeforeBusinessDispatch() {
        ToolCallContext context = ToolCallContext.of(
                new AuthPrincipal(42L, "alice", "Alice", "CUSTOMER"), 7L, "trace-test");

        ToolResult result = executor.execute(context, ToolNames.QUERY_ORDER, "{\"orderNo\":\"bad-order\"}");

        assertFalse(result.success());
        assertEquals("INVALID_ARGUMENT", result.errorCode());
        verify(orderService, never()).findOwnedOrder(org.mockito.ArgumentMatchers.anyString(),
                org.mockito.ArgumentMatchers.anyLong());
    }

    @Test
    void slowBusinessToolReturnsControlledTimeout() {
        properties.getAgent().setToolTimeoutMs(100);
        when(orderService.recentOrders(42L, 5)).thenAnswer(invocation -> {
            Thread.sleep(1_000);
            return List.of();
        });
        ToolCallContext context = ToolCallContext.of(
                new AuthPrincipal(42L, "alice", "Alice", "CUSTOMER"), 7L, "trace-test");

        ToolResult result = executor.execute(context, ToolNames.QUERY_ORDER, "{}");

        assertFalse(result.success());
        assertEquals("TOOL_TIMEOUT", result.errorCode());
    }
}
