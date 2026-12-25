package com.example.ai.aftersales;

import com.example.ai.common.exception.BizException;

public enum AftersalesType {
    REFUND_ONLY("仅退款"),
    RETURN_REFUND("退货退款"),
    EXCHANGE("换货");

    private final String label;

    AftersalesType(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean isRefund() {
        return this == REFUND_ONLY || this == RETURN_REFUND;
    }

    public static AftersalesType parse(String value) {
        if (value == null) {
            throw BizException.badRequest("售后类型不能为空");
        }
        try {
            return AftersalesType.valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw BizException.badRequest("不支持的售后类型: " + value + "（可选 REFUND_ONLY / RETURN_REFUND / EXCHANGE）");
        }
    }

    public static String labelOf(String value) {
        try {
            return AftersalesType.valueOf(value).label();
        } catch (Exception e) {
            return value;
        }
    }
}
