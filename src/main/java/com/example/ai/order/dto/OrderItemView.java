package com.example.ai.order.dto;

import com.example.ai.order.OrderItem;

import java.math.BigDecimal;

public record OrderItemView(
        Long id,
        String productId,
        String skuName,
        String productName,
        String category,
        Integer quantity,
        BigDecimal unitPrice,
        BigDecimal subtotal
) {
    public static OrderItemView from(OrderItem item) {
        return new OrderItemView(item.getId(), item.getProductId(), item.getSkuName(), item.getProductName(),
                item.getCategory(), item.getQuantity(), item.getUnitPrice(), item.getSubtotal());
    }
}
