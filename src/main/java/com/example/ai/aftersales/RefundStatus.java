package com.example.ai.aftersales;

public enum RefundStatus {
    PROCESSING("退款处理中"),
    SUCCESS("退款成功"),
    FAILED("退款失败");

    private final String label;

    RefundStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static String labelOf(String value) {
        try {
            return RefundStatus.valueOf(value).label();
        } catch (Exception e) {
            return value;
        }
    }
}
