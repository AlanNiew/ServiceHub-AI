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
public class AftersalesApplication {
    private Long id;
    private String applicationNo;
    private Long orderId;
    private String orderNo;
    private Long userId;
    private String type;
    private String reason;
    private String description;
    private String status;
    private BigDecimal requestedAmount;
    private BigDecimal eligibleAmount;
    private BigDecimal approvedAmount;
    private String idempotencyKey;
    /**
     * {@code "ACTIVE"} while the application is open; cleared to {@code NULL} on terminal states
     * so the unique index only enforces "one active application per order".
     */
    private String activeKey;
    private String statusReason;
    private Long approverId;
    private LocalDateTime approvedAt;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
