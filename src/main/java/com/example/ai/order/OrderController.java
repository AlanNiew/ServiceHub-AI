package com.example.ai.order;

import com.example.ai.common.api.ApiResponse;
import com.example.ai.common.api.PageResult;
import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.common.security.SecurityUtils;
import com.example.ai.order.dto.OrderDetailView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@Tag(name = "订单")
@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @Operation(summary = "分页查询订单（客户仅看自己的，员工可看全部）")
    @GetMapping
    public ApiResponse<PageResult<Order>> list(@RequestParam(required = false) String status,
                                               @RequestParam(required = false) Long userId,
                                               @RequestParam(required = false)
                                               @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
                                               @RequestParam(required = false)
                                               @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
                                               @RequestParam(defaultValue = "1") int page,
                                               @RequestParam(defaultValue = "10") int size) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        Long effectiveUserId = principal.isStaff() ? userId : principal.id();
        return ApiResponse.ok(orderService.list(effectiveUserId, status, fromDate, toDate, page, size));
    }

    @Operation(summary = "订单详情（含明细）")
    @GetMapping("/{id}")
    public ApiResponse<OrderDetailView> detail(@PathVariable Long id) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        return ApiResponse.ok(orderService.detail(id, principal.id(), principal.isStaff()));
    }
}
