package com.example.ai.logistics;

public enum LogisticsStatus {
    CREATED("已揽收"),
    IN_TRANSIT("运输中"),
    OUT_FOR_DELIVERY("派送中"),
    SIGNED("已签收"),
    EXCEPTION("物流异常");

    private final String label;

    LogisticsStatus(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public static String labelOf(String status) {
        try {
            return LogisticsStatus.valueOf(status).label();
        } catch (Exception e) {
            return status;
        }
    }
}
