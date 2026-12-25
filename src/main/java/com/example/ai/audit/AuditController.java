package com.example.ai.audit;

import com.example.ai.common.api.ApiResponse;
import com.example.ai.common.api.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/audit")
@RequiredArgsConstructor
public class AuditController {

    private final OperationAuditMapper auditMapper;

    @GetMapping("/operations")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<PageResult<OperationAudit>> operations(@RequestParam(required = false) String action,
                                                              @RequestParam(required = false) Long userId,
                                                              @RequestParam(defaultValue = "1") int page,
                                                              @RequestParam(defaultValue = "20") int size) {
        int p = Math.max(page, 1);
        int s = Math.min(Math.max(size, 1), 100);
        long total = auditMapper.countPage(action, userId);
        return ApiResponse.ok(PageResult.of(auditMapper.selectPage(action, userId, (p - 1) * s, s), total, p, s));
    }
}
