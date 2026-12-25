package com.example.ai.chat;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

@JsonIgnoreProperties(ignoreUnknown = true)
public record IntentResult(String intent, double confidence, String reason) {

    public static final String KNOWLEDGE = "KNOWLEDGE";
    public static final String ORDER_QUERY = "ORDER_QUERY";
    public static final String LOGISTICS_QUERY = "LOGISTICS_QUERY";
    public static final String REFUND_REQUEST = "REFUND_REQUEST";
    public static final String CONFIRM = "CONFIRM";
    public static final String CANCEL = "CANCEL";
    public static final String GREETING = "GREETING";
    public static final String HUMAN_SERVICE = "HUMAN_SERVICE";
    public static final String UNKNOWN = "UNKNOWN";

    public String normalizedIntent() {
        if (intent == null) {
            return UNKNOWN;
        }
        return switch (intent.trim().toUpperCase()) {
            case KNOWLEDGE, ORDER_QUERY, LOGISTICS_QUERY, REFUND_REQUEST, CONFIRM, CANCEL, GREETING, HUMAN_SERVICE -> intent.trim().toUpperCase();
            default -> UNKNOWN;
        };
    }
}
