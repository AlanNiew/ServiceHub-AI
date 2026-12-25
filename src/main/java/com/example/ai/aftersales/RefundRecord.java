package com.example.ai.aftersales;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RefundRecord {
    private Long id;
    private Long applicationId;
    private String orderNo;
    private Long userId;
    private String refundNo;
    private BigDecimal amount;
    private String status;
    private String failReason;
    private Integer retryCount;
    private String gatewayTxnNo;
    private LocalDateTime executedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
