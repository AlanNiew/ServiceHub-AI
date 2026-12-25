package com.example.ai.aftersales;

public enum AftersalesStatus {
    PENDING("待审核"),
    APPROVED("已通过"),
    REJECTED("已拒绝"),
    REFUNDING("退款中"),
    REFUNDED("已退款"),
    REFUND_FAILED("退款失败"),
    RETURNING("退货中"),
    RETURNED("已退货"),
    COMPLETED("已完成"),
    CANCELLED("已取消");

    private final String label;

    AftersalesStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static String labelOf(String value) {
        try {
            return AftersalesStatus.valueOf(value).label();
        } catch (Exception e) {
            return value;
        }
    }
}
