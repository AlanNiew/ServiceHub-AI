package com.example.ai.logistics;

import com.example.ai.common.api.ApiResponse;
import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.common.security.SecurityUtils;
import com.example.ai.order.OrderService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@Tag(name = "物流")
@RestController
@RequestMapping("/api/orders")
public class LogisticsController {

    private final LogisticsService logisticsService;
    private final OrderService orderService;

    public LogisticsController(LogisticsService logisticsService, OrderService orderService) {
        this.logisticsService = logisticsService;
        this.orderService = orderService;
    }

    @Operation(summary = "查询订单物流轨迹")
    @GetMapping("/{orderId}/tracking")
    public ApiResponse<Map<String, Object>> tracking(@PathVariable Long orderId) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        // Performs the ownership / existence check before exposing tracking data.
        orderService.detail(orderId, principal.id(), principal.isStaff());
        return ApiResponse.ok(logisticsService.requireTrackingByOrderId(orderId));
    }
}
