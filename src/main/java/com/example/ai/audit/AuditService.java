package com.example.ai.audit;

import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.common.security.SecurityUtils;
import com.example.ai.common.trace.TraceContext;
import com.example.ai.common.util.IpUtils;
import com.example.ai.common.util.SensitiveMasker;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * Persists an immutable audit trail for security- and business-critical actions.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditService {

    private final OperationAuditMapper auditMapper;

    public void log(String action, String resourceType, String resourceId, String detail) {
        log(action, resourceType, resourceId, detail, "SUCCESS");
    }

    public void log(String action, String resourceType, String resourceId, String detail, String result) {
        AuthPrincipal principal = SecurityUtils.currentUserOrNull();
        logAs(principal == null ? null : principal.id(),
                principal == null ? null : principal.username(),
                principal == null ? null : principal.role(),
                action, resourceType, resourceId, detail, result);
    }

    public void logAs(Long userId, String username, String role, String action, String resourceType,
                      String resourceId, String detail, String result) {
        try {
            OperationAudit audit = OperationAudit.builder()
                    .traceId(TraceContext.currentTraceId())
                    .userId(userId)
                    .username(username)
                    .role(role)
                    .action(action)
                    .resourceType(resourceType)
                    .resourceId(resourceId)
                    .detail(SensitiveMasker.truncate(SensitiveMasker.mask(detail), 1000))
                    .result(result == null ? "SUCCESS" : result)
                    .ip(IpUtils.currentIp())
                    .createdAt(LocalDateTime.now())
                    .build();
            auditMapper.insert(audit);
        } catch (Exception e) {
            log.error("Failed to persist audit log: action={}, type={}, error={}", action,
                    e.getClass().getSimpleName(), SensitiveMasker.maskAndTruncate(e.getMessage(), 300));
        }
    }
}
