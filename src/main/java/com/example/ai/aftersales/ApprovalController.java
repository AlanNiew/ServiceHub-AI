package com.example.ai.aftersales;

import com.example.ai.aftersales.dto.AftersalesApplicationView;
import com.example.ai.aftersales.dto.ApprovalDecisionRequest;
import com.example.ai.common.api.ApiResponse;
import com.example.ai.common.api.PageResult;
import com.example.ai.common.security.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@Tag(name = "售后审批")
@RestController
@RequestMapping("/api/approvals")
@PreAuthorize("hasAnyRole('AGENT','ADMIN')")
public class ApprovalController {

    private final AftersalesService aftersalesService;

    public ApprovalController(AftersalesService aftersalesService) {
        this.aftersalesService = aftersalesService;
    }

    @Operation(summary = "待审核售后申请列表")
    @GetMapping("/pending")
    public ApiResponse<PageResult<AftersalesApplicationView>> pending(@RequestParam(defaultValue = "1") int page,
                                                                      @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.ok(aftersalesService.list(null, AftersalesStatus.PENDING.name(), page, size));
    }

    @Operation(summary = "审核通过（退款类自动执行退款，换货类置为已通过）")
    @PostMapping("/{applicationId}/approve")
    public ApiResponse<AftersalesApplicationView> approve(@PathVariable Long applicationId,
                                                          @Valid @RequestBody(required = false) ApprovalDecisionRequest request) {
        String remark = request == null ? null : request.remark();
        return ApiResponse.ok(aftersalesService.approve(applicationId, remark, SecurityUtils.currentUser()));
    }

    @Operation(summary = "驳回售后申请（必须填写原因）")
    @PostMapping("/{applicationId}/reject")
    public ApiResponse<AftersalesApplicationView> reject(@PathVariable Long applicationId,
                                                         @Valid @RequestBody ApprovalDecisionRequest request) {
        return ApiResponse.ok(aftersalesService.reject(applicationId, request.remark(), SecurityUtils.currentUser()));
    }

    @Operation(summary = "退款失败后重试执行退款")
    @PostMapping("/{applicationId}/retry-refund")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<AftersalesApplicationView> retryRefund(@PathVariable Long applicationId) {
        return ApiResponse.ok(aftersalesService.retryRefund(applicationId, SecurityUtils.currentUser()));
    }
}
