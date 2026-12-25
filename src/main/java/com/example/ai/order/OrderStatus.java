package com.example.ai.order;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Order lifecycle with an explicit transition table so no code path can move an order
 * into an illegal state.
 */
public enum OrderStatus {
    PENDING_PAYMENT("待支付"),
    PAID("已支付"),
    SHIPPED("已发货"),
    COMPLETED("已完成"),
    CANCELLED("已取消"),
    REFUNDING("退款中"),
    REFUNDED("已退款"),
    CLOSED("已关闭");

    private final String label;

    OrderStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    private static final Map<OrderStatus, Set<OrderStatus>> ALLOWED = Map.of(
            PENDING_PAYMENT, EnumSet.of(PAID, CANCELLED, CLOSED),
            PAID, EnumSet.of(SHIPPED, REFUNDING, CANCELLED, CLOSED),
            SHIPPED, EnumSet.of(COMPLETED, REFUNDING),
            COMPLETED, EnumSet.of(REFUNDING, CLOSED),
            REFUNDING, EnumSet.of(REFUNDED, PAID, SHIPPED, COMPLETED, CANCELLED, CLOSED),
            REFUNDED, EnumSet.noneOf(OrderStatus.class),
            CANCELLED, EnumSet.noneOf(OrderStatus.class),
            CLOSED, EnumSet.noneOf(OrderStatus.class)
    );

    public boolean canTransitionTo(OrderStatus target) {
        return target != null && ALLOWED.getOrDefault(this, Set.of()).contains(target);
    }

    public static OrderStatus parse(String value) {
        return OrderStatus.valueOf(value.trim().toUpperCase());
    }

    /**
     * Safe label lookup for raw status strings coming from the database.
     */
    public static String labelOf(String value) {
        if (value == null || value.isBlank()) {
            return "";
        }
        try {
            return OrderStatus.parse(value).label();
        } catch (IllegalArgumentException e) {
            return value;
        }
    }
}
