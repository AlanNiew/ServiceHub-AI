package com.example.ai.common.config;

import com.example.ai.auth.UserAccount;
import com.example.ai.auth.UserMapper;
import com.example.ai.common.security.UserRole;
import com.example.ai.logistics.LogisticsMapper;
import com.example.ai.logistics.LogisticsOrder;
import com.example.ai.logistics.LogisticsTrack;
import com.example.ai.order.Order;
import com.example.ai.order.OrderItem;
import com.example.ai.order.OrderItemMapper;
import com.example.ai.order.OrderMapper;
import com.example.ai.order.OrderStatus;
import com.example.ai.order.Product;
import com.example.ai.order.ProductMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/** Seeds local demo accounts, varied orders, order items, and tracking data once. */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "app.demo-data.enabled", havingValue = "true", matchIfMissing = true)
public class DemoDataBootstrap implements ApplicationRunner {

    private static final String DEMO_PASSWORD = "Demo123456";
    private static final int ORDER_COUNT = 20;

    private final UserMapper userMapper;
    private final OrderMapper orderMapper;
    private final OrderItemMapper orderItemMapper;
    private final LogisticsMapper logisticsMapper;
    private final ProductMapper productMapper;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        UserAccount customer = ensureUser("demo_customer", "演示客户", UserRole.CUSTOMER);
        ensureUser("demo_agent", "演示客服", UserRole.AGENT);
        ensureUser("demo_admin", "演示管理员", UserRole.ADMIN);
        seedProducts();
        if (orderMapper.countPage(customer.getId(), null) > 0) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        for (int i = 0; i < ORDER_COUNT; i++) {
            OrderStatus status = OrderStatus.values()[i % OrderStatus.values().length];
            seedOrder(customer.getId(), i + 1, status, now);
        }
        log.info("Seeded {} demo orders for user {}", ORDER_COUNT, customer.getUsername());
    }

    private void seedProducts() {
        LocalDateTime now = LocalDateTime.now();
        for (int i = 1; i <= ORDER_COUNT; i++) {
            String productId = productId(i);
            if (productMapper.findById(productId) != null) {
                continue;
            }
            BigDecimal price = BigDecimal.valueOf(50L + i * 10L).setScale(2);
            productMapper.insert(Product.builder()
                    .productId(productId)
                    .productName("演示商品 " + i)
                    .category("GENERAL")
                    .price(price)
                    .stock(100)
                    .enabled(true)
                    .createdAt(now)
                    .updatedAt(now)
                    .build());
        }
    }

    private UserAccount ensureUser(String username, String displayName, UserRole role) {
        UserAccount user = userMapper.findByUsername(username);
        if (user != null) {
            return user;
        }
        LocalDateTime now = LocalDateTime.now();
        UserAccount created = UserAccount.builder()
                .username(username)
                .passwordHash(passwordEncoder.encode(DEMO_PASSWORD))
                .displayName(displayName)
                .role(role.name())
                .enabled(true)
                .createdAt(now)
                .updatedAt(now)
                .build();
        userMapper.insert(created);
        return created;
    }

    private void seedOrder(Long userId, int sequence, OrderStatus status, LocalDateTime now) {
        LocalDateTime orderTime = now.minusDays(20L - sequence);
        LocalDateTime payTime = status == OrderStatus.PENDING_PAYMENT || status == OrderStatus.CANCELLED
                ? null : orderTime.plusHours(1);
        LocalDateTime shipTime = status == OrderStatus.SHIPPED || status == OrderStatus.COMPLETED
                ? orderTime.plusDays(1) : null;
        LocalDateTime completeTime = status == OrderStatus.COMPLETED ? orderTime.plusDays(3) : null;
        BigDecimal amount = BigDecimal.valueOf(50L + sequence * 10L).setScale(2);
        String orderNo = "SO" + now.format(DateTimeFormatter.ofPattern("yyyyMMdd"))
                + String.format("%06d", sequence);
        Order order = Order.builder()
                .orderNo(orderNo)
                .userId(userId)
                .status(status.name())
                .statusReason("演示订单")
                .totalAmount(amount)
                .discountAmount(BigDecimal.ZERO.setScale(2))
                .payableAmount(amount)
                .refundedAmount(status == OrderStatus.REFUNDED ? amount : BigDecimal.ZERO.setScale(2))
                .paymentMethod(payTime == null ? null : "DEMO")
                .paymentStatus(payTime == null ? "UNPAID" : "PAID")
                .receiverName("演示客户")
                .receiverPhone("13800000000")
                .receiverAddress("演示地址")
                .buyerNote("本地演示数据")
                .orderTime(orderTime)
                .payTime(payTime)
                .shipTime(shipTime)
                .completeTime(completeTime)
                .cancelTime(status == OrderStatus.CANCELLED ? orderTime.plusHours(2) : null)
                .version(0)
                .createdAt(orderTime)
                .updatedAt(orderTime)
                .build();
        orderMapper.insert(order);

        OrderItem item = OrderItem.builder()
                .orderId(order.getId())
                .productId(productId(sequence))
                .skuName("DEMO-SKU-" + sequence)
                .productName("演示商品 " + sequence)
                .category("GENERAL")
                .quantity(1)
                .unitPrice(amount)
                .subtotal(amount)
                .createdAt(orderTime)
                .build();
        orderItemMapper.insert(item);

        if (shipTime != null) {
            seedLogistics(order, status == OrderStatus.COMPLETED, shipTime, now);
        }
    }

    private static String productId(int sequence) {
        return String.format("DEMO-P-%03d", sequence);
    }

    private void seedLogistics(Order order, boolean delivered, LocalDateTime shippedAt, LocalDateTime now) {
        String trackingNo = "SF" + order.getOrderNo().substring(2);
        LogisticsOrder logistics = LogisticsOrder.builder()
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .carrier("顺丰速运")
                .trackingNo(trackingNo)
                .status(delivered ? "DELIVERED" : "IN_TRANSIT")
                .shippedAt(shippedAt)
                .deliveredAt(delivered ? shippedAt.plusDays(2) : null)
                .lastSyncAt(now)
                .createdAt(shippedAt)
                .updatedAt(now)
                .build();
        logisticsMapper.insertLogistics(logistics);
        logisticsMapper.insertTrack(LogisticsTrack.builder()
                .logisticsId(logistics.getId())
                .trackingNo(trackingNo)
                .trackTime(shippedAt)
                .location("上海分拨中心")
                .description("快件已揽收")
                .createdAt(shippedAt)
                .build());
        if (delivered) {
            LocalDateTime deliveredAt = shippedAt.plusDays(2);
            logisticsMapper.insertTrack(LogisticsTrack.builder()
                    .logisticsId(logistics.getId())
                    .trackingNo(trackingNo)
                    .trackTime(deliveredAt)
                    .location("收件地址")
                    .description("快件已签收")
                    .createdAt(deliveredAt)
                    .build());
        }
    }
}
