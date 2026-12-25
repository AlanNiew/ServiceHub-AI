package com.example.ai.aftersales.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record EligibilityView(
        String orderNo,
        String orderStatus,
        String orderStatusLabel,
        String type,
        String typeLabel,
        boolean eligible,
        BigDecimal eligibleAmount,
        BigDecimal requestedAmount,
        LocalDateTime deadline,
        int windowDays,
        String windowRule,
        String reason,
        boolean hasActiveApplication,
        String activeApplicationNo
) {
}
