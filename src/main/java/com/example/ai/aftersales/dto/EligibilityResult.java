package com.example.ai.aftersales.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record EligibilityResult(
        boolean eligible,
        BigDecimal eligibleAmount,
        String reason,
        LocalDateTime deadline,
        int windowDays,
        String windowRule
) {
}
