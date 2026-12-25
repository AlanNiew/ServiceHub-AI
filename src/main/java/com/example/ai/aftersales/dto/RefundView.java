package com.example.ai.aftersales.dto;

import com.example.ai.aftersales.RefundRecord;
import com.example.ai.aftersales.RefundStatus;

import java.math.BigDecimal;
import java.time.LocalDateTime;

public record RefundView(
        Long id,
        String refundNo,
        BigDecimal amount,
        String status,
        String statusLabel,
        String failReason,
        Integer retryCount,
        String gatewayTxnNo,
        LocalDateTime executedAt
) {
    public static RefundView from(RefundRecord record) {
        if (record == null) {
            return null;
        }
        return new RefundView(record.getId(), record.getRefundNo(), record.getAmount(), record.getStatus(),
                RefundStatus.labelOf(record.getStatus()), record.getFailReason(), record.getRetryCount(),
                record.getGatewayTxnNo(), record.getExecutedAt());
    }
}
