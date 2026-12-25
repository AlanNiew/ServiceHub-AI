package com.example.ai.order.dto;

import com.example.ai.order.Order;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record OrderDetailView(
        Long id,
        String orderNo,
        Long userId,
        String status,
        String statusLabel,
        String statusReason,
        BigDecimal totalAmount,
        BigDecimal discountAmount,
        BigDecimal payableAmount,
        BigDecimal refundedAmount,
        String paymentMethod,
        String paymentStatus,
        String receiverName,
        String receiverPhone,
        String receiverAddress,
        String buyerNote,
        LocalDateTime orderTime,
        LocalDateTime payTime,
        LocalDateTime shipTime,
        LocalDateTime completeTime,
        LocalDateTime cancelTime,
        List<OrderItemView> items
) {
    public static OrderDetailView of(Order order, List<OrderItemView> items) {
        return new OrderDetailView(order.getId(), order.getOrderNo(), order.getUserId(), order.getStatus(),
                com.example.ai.order.OrderStatus.valueOf(order.getStatus()).label(),
                order.getStatusReason(), order.getTotalAmount(), order.getDiscountAmount(), order.getPayableAmount(),
                order.getRefundedAmount(), order.getPaymentMethod(), order.getPaymentStatus(),
                order.getReceiverName(), order.getReceiverPhone(), order.getReceiverAddress(), order.getBuyerNote(),
                order.getOrderTime(), order.getPayTime(), order.getShipTime(), order.getCompleteTime(),
                order.getCancelTime(), items);
    }
}
