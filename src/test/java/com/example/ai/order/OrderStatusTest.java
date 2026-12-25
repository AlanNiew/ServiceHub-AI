package com.example.ai.order;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OrderStatusTest {

    @Test
    void allowsOnlyDeclaredForwardTransitions() {
        assertTrue(OrderStatus.PENDING_PAYMENT.canTransitionTo(OrderStatus.PAID));
        assertTrue(OrderStatus.PAID.canTransitionTo(OrderStatus.REFUNDING));
        assertTrue(OrderStatus.REFUNDING.canTransitionTo(OrderStatus.REFUNDED));
        assertFalse(OrderStatus.PENDING_PAYMENT.canTransitionTo(OrderStatus.SHIPPED));
        assertFalse(OrderStatus.REFUNDED.canTransitionTo(OrderStatus.PAID));
        assertFalse(OrderStatus.CANCELLED.canTransitionTo(OrderStatus.REFUNDING));
    }

    @Test
    void rejectsNullTransitionTarget() {
        assertFalse(OrderStatus.PAID.canTransitionTo(null));
    }
}
