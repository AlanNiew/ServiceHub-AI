package com.example.ai.aftersales;

import com.example.ai.audit.AuditService;
import com.example.ai.common.config.AppProperties;
import com.example.ai.aftersales.dto.EligibilityResult;
import com.example.ai.order.Order;
import com.example.ai.order.OrderMapper;
import com.example.ai.order.OrderService;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class AftersalesServiceTest {

    private final AppProperties properties = new AppProperties();
    private final AftersalesService service = new AftersalesService(
            mock(AftersalesApplicationMapper.class), mock(ApprovalRecordMapper.class),
            mock(RefundRecordMapper.class), mock(OrderMapper.class), mock(OrderService.class),
            mock(AuditService.class), properties);

    @Test
    void calculatesRemainingRefundAmountForEligibleCompletedOrder() {
        Order order = Order.builder()
                .status("COMPLETED")
                .completeTime(LocalDateTime.now().minusDays(2))
                .payableAmount(new BigDecimal("120.00"))
                .refundedAmount(new BigDecimal("25.50"))
                .build();

        EligibilityResult result = service.evaluate(order, AftersalesType.REFUND_ONLY);

        assertTrue(result.eligible());
        assertEquals(new BigDecimal("94.50"), result.eligibleAmount());
    }

    @Test
    void rejectsUnpaidOrderAndNonRefundableAmount() {
        Order unpaid = Order.builder().status("PENDING_PAYMENT")
                .orderTime(LocalDateTime.now()).payableAmount(new BigDecimal("10.00")).build();
        EligibilityResult unpaidResult = service.evaluate(unpaid, AftersalesType.REFUND_ONLY);
        assertFalse(unpaidResult.eligible());

        Order fullyRefunded = Order.builder().status("COMPLETED")
                .completeTime(LocalDateTime.now().minusDays(1))
                .payableAmount(new BigDecimal("10.00"))
                .refundedAmount(new BigDecimal("10.00")).build();
        EligibilityResult refundedResult = service.evaluate(fullyRefunded, AftersalesType.REFUND_ONLY);
        assertFalse(refundedResult.eligible());
        assertEquals(BigDecimal.ZERO.setScale(2), refundedResult.eligibleAmount());
    }
}
