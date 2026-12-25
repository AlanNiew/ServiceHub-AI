package com.example.ai.aftersales;

import com.example.ai.audit.AuditService;
import com.example.ai.aftersales.dto.EligibilityResult;
import com.example.ai.common.config.AppProperties;
import com.example.ai.common.exception.BizException;
import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.order.Order;
import com.example.ai.order.OrderMapper;
import com.example.ai.order.OrderService;
import com.example.ai.order.OrderStatus;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AftersalesServiceTest {

    private final AppProperties properties = new AppProperties();
    private final AftersalesApplicationMapper applicationMapper = mock(AftersalesApplicationMapper.class);
    private final ApprovalRecordMapper approvalRecordMapper = mock(ApprovalRecordMapper.class);
    private final RefundRecordMapper refundRecordMapper = mock(RefundRecordMapper.class);
    private final OrderMapper orderMapper = mock(OrderMapper.class);
    private final OrderService orderService = mock(OrderService.class);
    private final AuditService auditService = mock(AuditService.class);
    private final AftersalesService service = new AftersalesService(
            applicationMapper, approvalRecordMapper, refundRecordMapper, orderMapper, orderService,
            auditService, properties);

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

    @Test
    void refusesToRetryARefundThatIsStillProcessing() {
        AftersalesApplication application = AftersalesApplication.builder()
                .id(42L).applicationNo("AS42").status(AftersalesStatus.REFUNDING.name()).build();
        when(applicationMapper.findById(42L)).thenReturn(application);

        assertThrows(BizException.class, () -> service.retryRefund(42L,
                new AuthPrincipal(9L, "admin", "Admin", "ADMIN")));
    }

    @Test
    void refusesASecondRetryWhenTheRefundClaimWasAlreadyTaken() {
        AftersalesApplication application = AftersalesApplication.builder()
                .id(43L).applicationNo("AS43").status(AftersalesStatus.REFUND_FAILED.name())
                .orderId(7L).activeKey("ACTIVE").build();
        RefundRecord refund = RefundRecord.builder().id(55L).status(RefundStatus.FAILED.name()).build();
        when(applicationMapper.findById(43L)).thenReturn(application);
        when(orderMapper.findById(7L)).thenReturn(Order.builder().id(7L).build());
        when(refundRecordMapper.findByApplicationId(43L)).thenReturn(refund);
        when(refundRecordMapper.transitionStatus(eq(55L), eq(RefundStatus.FAILED.name()),
                eq(RefundStatus.PROCESSING.name()), any(LocalDateTime.class))).thenReturn(0);

        assertThrows(BizException.class, () -> service.retryRefund(43L,
                new AuthPrincipal(9L, "admin", "Admin", "ADMIN")));
    }

    @Test
    void refusesToRetryWhenRefundRecordIsNotFailed() {
        AftersalesApplication application = AftersalesApplication.builder()
                .id(44L).applicationNo("AS44").status(AftersalesStatus.REFUND_FAILED.name()).orderId(8L).build();
        RefundRecord refund = RefundRecord.builder().id(56L).status(RefundStatus.PROCESSING.name()).build();
        when(applicationMapper.findById(44L)).thenReturn(application);
        when(orderMapper.findById(8L)).thenReturn(Order.builder().id(8L).build());
        when(refundRecordMapper.findByApplicationId(44L)).thenReturn(refund);

        assertThrows(BizException.class, () -> service.retryRefund(44L,
                new AuthPrincipal(9L, "admin", "Admin", "ADMIN")));
        verify(refundRecordMapper, never()).transitionStatus(eq(56L), eq(RefundStatus.FAILED.name()),
                eq(RefundStatus.PROCESSING.name()), any(LocalDateTime.class));
    }

    @Test
    void retriesFailedRefundAndKeepsPartialRefundOrderCompleted() {
        LocalDateTime now = LocalDateTime.now();
        AftersalesApplication failed = AftersalesApplication.builder()
                .id(45L).applicationNo("AS45").orderId(9L).orderNo("SO12345678").userId(3L)
                .type(AftersalesType.REFUND_ONLY.name()).status(AftersalesStatus.REFUND_FAILED.name())
                .requestedAmount(new BigDecimal("15.00")).eligibleAmount(new BigDecimal("100.00"))
                .approvedAmount(new BigDecimal("15.00")).approverId(4L).approvedAt(now)
                .activeKey("order-9").createdAt(now).updatedAt(now).build();
        AftersalesApplication refunded = AftersalesApplication.builder()
                .id(45L).applicationNo("AS45").orderId(9L).orderNo("SO12345678").userId(3L)
                .type(AftersalesType.REFUND_ONLY.name()).status(AftersalesStatus.REFUNDED.name())
                .requestedAmount(new BigDecimal("15.00")).eligibleAmount(new BigDecimal("100.00"))
                .approvedAmount(new BigDecimal("15.00")).approverId(4L).approvedAt(now)
                .createdAt(now).updatedAt(now).build();
        Order order = Order.builder().id(9L).orderNo("SO12345678").status("COMPLETED")
                .payableAmount(new BigDecimal("100.00")).refundedAmount(BigDecimal.ZERO)
                .completeTime(now.minusDays(1)).build();
        RefundRecord refund = RefundRecord.builder().id(57L).applicationId(45L).orderNo("SO12345678")
                .userId(3L).refundNo("RF45").amount(new BigDecimal("15.00"))
                .status(RefundStatus.FAILED.name()).retryCount(1).build();
        when(applicationMapper.findById(45L)).thenReturn(failed, refunded);
        when(orderMapper.findById(9L)).thenReturn(order);
        when(refundRecordMapper.findByApplicationId(45L)).thenReturn(refund);
        when(refundRecordMapper.transitionStatus(eq(57L), eq(RefundStatus.FAILED.name()),
                eq(RefundStatus.PROCESSING.name()), any(LocalDateTime.class))).thenReturn(1);
        when(applicationMapper.updateStatus(eq(45L), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(1);
        when(approvalRecordMapper.findByApplicationId(45L)).thenReturn(List.of());

        service.retryRefund(45L, new AuthPrincipal(8L, "admin", "Admin", "ADMIN"));

        verify(refundRecordMapper).updateResult(eq(57L), eq(RefundStatus.SUCCESS.name()), eq(null), eq(1),
                any(String.class), any(LocalDateTime.class), any(LocalDateTime.class));
        verify(orderService).transition(eq(order), eq(OrderStatus.COMPLETED), any(String.class));
        verify(orderService).addRefundedAmount(9L, new BigDecimal("15.00"));
        verify(auditService).log(eq("AFTERSALES_REFUND_SUCCESS"), eq("AFTERSALES"), eq("AS45"),
                any(String.class));
    }
}
