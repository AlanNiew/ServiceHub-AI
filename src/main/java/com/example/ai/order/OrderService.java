package com.example.ai.order;

import com.example.ai.audit.AuditService;
import com.example.ai.common.api.PageResult;
import com.example.ai.common.exception.BizException;
import com.example.ai.order.dto.OrderDetailView;
import com.example.ai.order.dto.OrderItemView;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Service
public class OrderService {

    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final AuditService auditService;

    public OrderService(OrderMapper orderMapper, OrderItemMapper orderItemMapper, AuditService auditService) {
        this.orderMapper = orderMapper;
        this.orderItemMapper = orderItemMapper;
        this.auditService = auditService;
    }

    public PageResult<Order> list(Long userId, String status, int page, int size) {
        return list(userId, status, null, null, page, size);
    }

    public PageResult<Order> list(Long userId, String status, LocalDate fromDate, LocalDate toDate,
                                  int page, int size) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw BizException.badRequest("开始日期不能晚于结束日期");
        }
        int p = Math.max(page, 1);
        int s = Math.min(Math.max(size, 1), 100);
        String normalized = normalizeStatus(status);
        LocalDateTime fromInclusive = fromDate == null ? null : fromDate.atStartOfDay();
        LocalDateTime toExclusive = toDate == null ? null : toDate.plusDays(1).atStartOfDay();
        long total = orderMapper.countPageByFilter(userId, normalized, fromInclusive, toExclusive);
        List<Order> records = orderMapper.selectPageByFilter(userId, normalized, fromInclusive, toExclusive,
                (p - 1) * s, s);
        return PageResult.of(records, total, p, s);
    }

    public Order requireOrder(Long orderId) {
        Order order = orderMapper.findById(orderId);
        if (order == null) {
            throw BizException.notFound("订单不存在");
        }
        return order;
    }

    public OrderDetailView detail(Long orderId, Long requesterId, boolean staff) {
        Order order = requireOrder(orderId);
        if (!staff && !order.getUserId().equals(requesterId)) {
            // Do not leak existence of other users' orders.
            throw BizException.notFound("订单不存在");
        }
        return toDetailView(order);
    }

    public OrderDetailView toDetailView(Order order) {
        List<OrderItemView> items = orderItemMapper.findByOrderId(order.getId()).stream().map(OrderItemView::from).toList();
        return OrderDetailView.of(order, items);
    }

    public Order findOwnedOrder(String orderNo, Long userId) {
        Order order = orderMapper.findByOrderNoAndUserId(orderNo, userId);
        if (order == null) {
            throw BizException.notFound("未找到该订单，请确认订单号是否正确");
        }
        return order;
    }

    public List<Order> recentOrders(Long userId, int limit) {
        return orderMapper.findRecentByUserId(userId, limit);
    }

    public List<OrderItem> items(Long orderId) {
        return orderItemMapper.findByOrderId(orderId);
    }

    /**
     * Optimistic-lock transition guarded by {@link OrderStatus#canTransitionTo(OrderStatus)}.
     */
    @Transactional
    public Order transition(Order order, OrderStatus target, String reason) {
        OrderStatus current = OrderStatus.parse(order.getStatus());
        if (!current.canTransitionTo(target)) {
            throw BizException.conflict("订单状态不允许从 " + current.name() + " 变更为 " + target.name());
        }
        LocalDateTime now = LocalDateTime.now();
        order.setStatusReason(reason);
        order.setStatus(target.name());
        switch (target) {
            case PAID -> {
                order.setPaymentStatus("PAID");
                order.setPayTime(now);
            }
            case SHIPPED -> order.setShipTime(now);
            case COMPLETED -> order.setCompleteTime(now);
            case CANCELLED -> order.setCancelTime(now);
            case REFUNDED -> order.setPaymentStatus("REFUNDED");
            default -> {
            }
        }
        order.setUpdatedAt(now);
        int rows = orderMapper.updateStatus(order);
        if (rows == 0) {
            throw BizException.conflict("订单状态已被其他操作更新，请刷新后重试");
        }
        order.setVersion(order.getVersion() + 1);
        return order;
    }

    public void addRefundedAmount(Long orderId, BigDecimal delta) {
        orderMapper.addRefundedAmount(orderId, delta, LocalDateTime.now());
    }

    public void recordStatusAudit(Order order, String action, String detail) {
        auditService.log(action, "ORDER", order.getOrderNo(), detail);
    }

    public String normalizeStatus(String status) {
        if (status == null || status.isBlank()) {
            return null;
        }
        try {
            return OrderStatus.parse(status).name();
        } catch (IllegalArgumentException e) {
            throw BizException.badRequest("未知的订单状态: " + status);
        }
    }
}
