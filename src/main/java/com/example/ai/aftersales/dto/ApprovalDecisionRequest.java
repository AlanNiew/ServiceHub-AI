package com.example.ai.aftersales.dto;

import jakarta.validation.constraints.Size;

public record ApprovalDecisionRequest(
        @Size(max = 500, message = "审核备注不能超过500字")
        String remark
) {
}
