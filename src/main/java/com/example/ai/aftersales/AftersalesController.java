package com.example.ai.aftersales;

import com.example.ai.aftersales.dto.AftersalesApplicationView;
import com.example.ai.aftersales.dto.EligibilityView;
import com.example.ai.aftersales.dto.SubmitAftersalesRequest;
import com.example.ai.common.api.ApiResponse;
import com.example.ai.common.api.PageResult;
import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "售后")
@RestController
@RequestMapping("/api/aftersales")
public class AftersalesController {

    private final AftersalesService aftersalesService;

    public AftersalesController(AftersalesService aftersalesService) {
        this.aftersalesService = aftersalesService;
    }

    @Operation(summary = "提交售后申请（支持 Idempotency-Key 幂等）")
    @PostMapping
    public ApiResponse<AftersalesApplicationView> submit(
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody SubmitAftersalesRequest request) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        return ApiResponse.ok(aftersalesService.submit(principal, request, idempotencyKey));
    }

    @Operation(summary = "售后资格与可退金额预检")
    @GetMapping("/eligibility")
    public ApiResponse<EligibilityView> eligibility(@RequestParam String orderNo, @RequestParam String type) {
        return ApiResponse.ok(aftersalesService.eligibility(SecurityUtils.currentUser().id(), orderNo, type));
    }

    @Operation(summary = "分页查询售后申请（客户仅看自己的，员工可看全部）")
    @GetMapping
    public ApiResponse<PageResult<AftersalesApplicationView>> list(@RequestParam(required = false) String status,
                                                                   @RequestParam(required = false) Long userId,
                                                                   @RequestParam(defaultValue = "1") int page,
                                                                   @RequestParam(defaultValue = "10") int size) {
        AuthPrincipal principal = SecurityUtils.currentUser();
        Long effectiveUserId = principal.isStaff() ? userId : principal.id();
        return ApiResponse.ok(aftersalesService.list(effectiveUserId, status, page, size));
    }

    @Operation(summary = "售后申请详情（含审批记录与退款记录）")
    @GetMapping("/{id}")
    public ApiResponse<AftersalesApplicationView> detail(@PathVariable Long id) {
        return ApiResponse.ok(aftersalesService.detail(id, SecurityUtils.currentUser()));
    }

    @Operation(summary = "取消待审核的售后申请")
    @PostMapping("/{id}/cancel")
    public ApiResponse<AftersalesApplicationView> cancel(@PathVariable Long id) {
        return ApiResponse.ok(aftersalesService.cancel(id, SecurityUtils.currentUser()));
    }
}
