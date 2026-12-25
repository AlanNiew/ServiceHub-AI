package com.example.ai.aftersales.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AftersalesApplicationView(
        Long id,
        String applicationNo,
        Long orderId,
        String orderNo,
        String orderStatus,
        String orderStatusLabel,
        Long userId,
        String type,
        String typeLabel,
        String reason,
        String description,
        String status,
        String statusLabel,
        BigDecimal requestedAmount,
        BigDecimal eligibleAmount,
        BigDecimal approvedAmount,
        String statusReason,
        Long approverId,
        LocalDateTime approvedAt,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        RefundView refund,
        List<ApprovalRecordView> approvals
) {
}
