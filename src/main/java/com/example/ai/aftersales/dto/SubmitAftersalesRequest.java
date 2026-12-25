package com.example.ai.aftersales.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record SubmitAftersalesRequest(
        @NotBlank(message = "订单号不能为空")
        @Size(max = 64, message = "订单号过长")
        String orderNo,

        @NotBlank(message = "售后类型不能为空")
        String type,

        @NotBlank(message = "售后原因不能为空")
        @Size(max = 120, message = "售后原因不能超过120字")
        String reason,

        @Size(max = 500, message = "问题描述不能超过500字")
        String description,

        @DecimalMin(value = "0.01", message = "退款金额必须大于0")
        @Digits(integer = 10, fraction = 2, message = "退款金额最多两位小数")
        BigDecimal requestedAmount,

        @Size(max = 64, message = "幂等键不能超过64位")
        String idempotencyKey
) {
}
