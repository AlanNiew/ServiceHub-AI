package com.example.ai.aftersales.dto;

import com.example.ai.aftersales.ApprovalRecord;

import java.time.LocalDateTime;

public record ApprovalRecordView(
        Long id,
        String action,
        Long operatorId,
        String operatorName,
        String operatorRole,
        String remark,
        LocalDateTime createdAt
) {
    public static ApprovalRecordView from(ApprovalRecord record) {
        return new ApprovalRecordView(record.getId(), record.getAction(), record.getOperatorId(),
                record.getOperatorName(), record.getOperatorRole(), record.getRemark(), record.getCreatedAt());
    }
}
