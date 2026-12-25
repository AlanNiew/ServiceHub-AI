package com.example.ai.aftersales;

import com.example.ai.aftersales.dto.AftersalesApplicationView;
import com.example.ai.aftersales.dto.ApprovalRecordView;
import com.example.ai.aftersales.dto.EligibilityResult;
import com.example.ai.aftersales.dto.EligibilityView;
import com.example.ai.aftersales.dto.RefundView;
import com.example.ai.aftersales.dto.SubmitAftersalesRequest;
import com.example.ai.audit.AuditService;
import com.example.ai.common.api.PageResult;
import com.example.ai.common.config.AppProperties;
import com.example.ai.common.exception.BizException;
import com.example.ai.common.security.AuthPrincipal;
import com.example.ai.order.Order;
import com.example.ai.order.OrderMapper;
import com.example.ai.order.OrderService;
import com.example.ai.order.OrderStatus;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * After-sales application lifecycle: submission with idempotency, eligibility rules,
 * staff approval / rejection, simulated refund execution and failure-retry.
 */
@Service
public class AftersalesService {

    private static final DateTimeFormatter NO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");
    private static final String SYSTEM_OPERATOR = "SYSTEM";

    private final AftersalesApplicationMapper applicationMapper;
    private final ApprovalRecordMapper approvalRecordMapper;
    private final RefundRecordMapper refundRecordMapper;
    private final OrderMapper orderMapper;
    private final OrderService orderService;
    private final AuditService auditService;
    private final AppProperties properties;
    private final AtomicInteger remainingSimulatedFailures = new AtomicInteger(-1);

    public AftersalesService(AftersalesApplicationMapper applicationMapper, ApprovalRecordMapper approvalRecordMapper,
                             RefundRecordMapper refundRecordMapper, OrderMapper orderMapper, OrderService orderService,
                             AuditService auditService, AppProperties properties) {
        this.applicationMapper = applicationMapper;
        this.approvalRecordMapper = approvalRecordMapper;
        this.refundRecordMapper = refundRecordMapper;
        this.orderMapper = orderMapper;
        this.orderService = orderService;
        this.auditService = auditService;
        this.properties = properties;
    }

    // ------------------------------------------------------------------ eligibility

    public EligibilityResult evaluate(Order order, AftersalesType type) {
        OrderStatus status = OrderStatus.parse(order.getStatus());
        if (status == OrderStatus.PENDING_PAYMENT) {
            return new EligibilityResult(false, BigDecimal.ZERO, "订单尚未支付，暂不支持申请售后", null, 0, null);
        }
        if (status == OrderStatus.CANCELLED || status == OrderStatus.CLOSED) {
            return new EligibilityResult(false, BigDecimal.ZERO, "订单已取消或关闭，无法申请售后", null, 0, null);
        }
        if (status == OrderStatus.REFUNDED) {
            return new EligibilityResult(false, BigDecimal.ZERO, "订单已全额退款，无法重复申请", null, 0, null);
        }
        if (status == OrderStatus.REFUNDING) {
            return new EligibilityResult(false, BigDecimal.ZERO, "订单正在退款处理中，请耐心等待或查看售后进度", null, 0, null);
        }

        AppProperties.Aftersales cfg = properties.getAftersales();
        LocalDateTime baseTime;
        int windowDays;
        String rule;
        if (status == OrderStatus.COMPLETED) {
            windowDays = cfg.getRefundWindowDays();
            baseTime = firstNonNull(order.getCompleteTime(), order.getShipTime(), order.getPayTime(), order.getOrderTime());
            rule = "订单完成后" + windowDays + "天内可申请售后";
        } else if (status == OrderStatus.SHIPPED) {
            windowDays = cfg.getRefundWindowShipmentDays();
            baseTime = firstNonNull(order.getShipTime(), order.getPayTime(), order.getOrderTime());
            rule = "订单发货后" + windowDays + "天内可申请售后";
        } else {
            windowDays = cfg.getRefundWindowShipmentDays();
            baseTime = firstNonNull(order.getPayTime(), order.getOrderTime());
            rule = "订单支付后" + windowDays + "天内可申请售后";
        }
        LocalDateTime deadline = baseTime.plusDays(windowDays);
        LocalDateTime now = LocalDateTime.now();

        BigDecimal remaining = nz(order.getPayableAmount()).subtract(nz(order.getRefundedAmount())).max(BigDecimal.ZERO)
                .setScale(2, RoundingMode.HALF_UP);
        BigDecimal eligibleAmount = type.isRefund() ? remaining : BigDecimal.ZERO;

        if (now.isAfter(deadline)) {
            return new EligibilityResult(false, eligibleAmount,
                    "已超过售后申请期限（" + rule + "，截止 " + deadline.toLocalDate() + "）", deadline, windowDays, rule);
        }
        if (type.isRefund() && eligibleAmount.compareTo(BigDecimal.ZERO) <= 0) {
            return new EligibilityResult(false, eligibleAmount, "订单已无可退金额", deadline, windowDays, rule);
        }
        return new EligibilityResult(true, eligibleAmount, null, deadline, windowDays, rule);
    }

    public EligibilityView eligibility(Long userId, String orderNo, String typeValue) {
        AftersalesType type = AftersalesType.parse(typeValue);
        Order order = orderMapper.findByOrderNoAndUserId(orderNo, userId);
        if (order == null) {
            throw BizException.notFound("未找到该订单，请确认订单号是否正确");
        }
        EligibilityResult result = evaluate(order, type);
        AftersalesApplication active = applicationMapper.findActiveByOrderId(order.getId());
        boolean eligible = result.eligible() && active == null;
        String reason = result.reason();
        if (active != null) {
            reason = "该订单已有正在处理中的售后申请（" + active.getApplicationNo() + "），请勿重复提交";
        }
        return new EligibilityView(order.getOrderNo(), order.getStatus(), OrderStatus.parse(order.getStatus()).label(),
                type.name(), type.label(), eligible, result.eligibleAmount(),
                type.isRefund() ? result.eligibleAmount() : BigDecimal.ZERO,
                result.deadline(), result.windowDays(), result.windowRule(), reason,
                active != null, active == null ? null : active.getApplicationNo());
    }

    // ------------------------------------------------------------------ submit

    @Transactional
    public AftersalesApplicationView submit(AuthPrincipal principal, SubmitAftersalesRequest request, String idempotencyHeader) {
        AftersalesType type = AftersalesType.parse(request.type());
        String reason = request.reason() == null ? "" : request.reason().trim();
        if (reason.isEmpty()) {
            throw BizException.badRequest("售后原因不能为空");
        }
        String key = firstNonBlank(idempotencyHeader, request.idempotencyKey());
        if (key != null && key.length() > 64) {
            throw BizException.badRequest("幂等键不能超过64位");
        }
        if (key != null) {
            AftersalesApplication existing = applicationMapper.findByUserAndIdempotency(principal.id(), key);
            if (existing != null) {
                // Idempotent replay: return the original application untouched.
                return viewOf(existing);
            }
        }

        Order order = orderMapper.findByOrderNoAndUserId(request.orderNo().trim(), principal.id());
        if (order == null) {
            throw BizException.notFound("未找到该订单，只能为自己的订单申请售后");
        }
        AftersalesApplication active = applicationMapper.findActiveByOrderId(order.getId());
        if (active != null) {
            throw BizException.conflict("该订单已有正在处理中的售后申请（" + active.getApplicationNo() + "），请勿重复提交");
        }
        EligibilityResult eligibility = evaluate(order, type);
        if (!eligibility.eligible()) {
            throw BizException.badRequest(eligibility.reason());
        }

        BigDecimal requestedAmount;
        if (type.isRefund()) {
            requestedAmount = request.requestedAmount() == null ? eligibility.eligibleAmount()
                    : request.requestedAmount().setScale(2, RoundingMode.HALF_UP);
            if (requestedAmount.compareTo(BigDecimal.ZERO) <= 0) {
                throw BizException.badRequest("退款金额必须大于0");
            }
            if (requestedAmount.compareTo(eligibility.eligibleAmount()) > 0) {
                throw BizException.badRequest("申请退款金额 ¥" + requestedAmount + " 超过可退金额 ¥" + eligibility.eligibleAmount());
            }
        } else {
            requestedAmount = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }

        LocalDateTime now = LocalDateTime.now();
        AftersalesApplication application = AftersalesApplication.builder()
                .applicationNo(generateNo("AS"))
                .orderId(order.getId())
                .orderNo(order.getOrderNo())
                .userId(principal.id())
                .type(type.name())
                .reason(reason)
                .description(request.description() == null ? null : request.description().trim())
                .status(AftersalesStatus.PENDING.name())
                .requestedAmount(requestedAmount)
                .eligibleAmount(eligibility.eligibleAmount())
                .idempotencyKey(key == null ? "auto-" + UUID.randomUUID() : key)
                .activeKey(activeKeyFor(order.getId()))
                .createdAt(now)
                .updatedAt(now)
                .build();
        try {
            applicationMapper.insert(application);
        } catch (DuplicateKeyException e) {
            if (key != null) {
                AftersalesApplication existing = applicationMapper.findByUserAndIdempotency(principal.id(), key);
                if (existing != null) {
                    return viewOf(existing);
                }
            }
            throw BizException.conflict("该订单已有正在处理中的售后申请，请勿重复提交");
        }

        recordApproval(application.getId(), "SUBMIT", principal, "用户提交" + type.label() + "申请：" + reason);
        auditService.log("AFTERSALES_SUBMIT", "AFTERSALES", application.getApplicationNo(),
                "提交" + type.label() + "申请，申请金额 " + requestedAmount + "，可退金额 " + eligibility.eligibleAmount());
        return viewOf(application);
    }

    // ------------------------------------------------------------------ approval

    @Transactional
    public AftersalesApplicationView approve(Long applicationId, String remark, AuthPrincipal operator) {
        AftersalesApplication application = require(applicationId);
        if (!AftersalesStatus.PENDING.name().equals(application.getStatus())) {
            throw BizException.conflict("该售后申请已处理，当前状态：" + AftersalesStatus.labelOf(application.getStatus()));
        }
        AftersalesType type = AftersalesType.parse(application.getType());
        Order order = orderMapper.findById(application.getOrderId());
        if (order == null) {
            throw BizException.notFound("关联订单不存在");
        }
        LocalDateTime now = LocalDateTime.now();
        String approveRemark = isBlank(remark) ? "审核通过" : remark.trim();

        if (type.isRefund()) {
            EligibilityResult eligibility = evaluate(order, type);
            if (!eligibility.eligible()) {
                throw BizException.badRequest("当前订单不满足退款条件：" + eligibility.reason());
            }
            // Approve at most what the customer asked for, never more than what is still refundable.
            BigDecimal approvedAmount = application.getRequestedAmount().min(eligibility.eligibleAmount())
                    .setScale(2, RoundingMode.HALF_UP);
            int rows = applicationMapper.updateStatus(application.getId(), AftersalesStatus.PENDING.name(),
                    AftersalesStatus.REFUNDING.name(), approveRemark, approvedAmount, operator.id(), now, application.getActiveKey(), now);
            if (rows == 0) {
                throw BizException.conflict("该售后申请已被其他客服处理，请刷新后重试");
            }
            // PAID/SHIPPED/COMPLETED -> REFUNDING (validated by OrderStatus transition table, optimistic lock).
            orderService.transition(order, OrderStatus.REFUNDING, "售后退款审核通过，退款处理中");
            recordApproval(application.getId(), "APPROVE", operator, approveRemark + "；批准退款金额 ¥" + approvedAmount);

            RefundRecord refund = RefundRecord.builder()
                    .applicationId(application.getId())
                    .orderNo(application.getOrderNo())
                    .userId(application.getUserId())
                    .refundNo("RF" + now.format(NO_FORMAT) + randomSuffix())
                    .amount(approvedAmount)
                    .status(RefundStatus.PROCESSING.name())
                    .retryCount(0)
                    .createdAt(now)
                    .updatedAt(now)
                    .build();
            refundRecordMapper.insert(refund);

            application.setStatus(AftersalesStatus.REFUNDING.name());
            application.setApprovedAmount(approvedAmount);
            application.setApproverId(operator.id());
            application.setApprovedAt(now);
            application.setStatusReason(approveRemark);
            auditService.log("AFTERSALES_APPROVE", "AFTERSALES", application.getApplicationNo(),
                    "审核通过，批准退款金额 ¥" + approvedAmount);

            executeRefundInternal(application, refund, order);
        } else {
            int rows = applicationMapper.updateStatus(application.getId(), AftersalesStatus.PENDING.name(),
                    AftersalesStatus.APPROVED.name(), approveRemark, BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP),
                    operator.id(), now, application.getActiveKey(), now);
            if (rows == 0) {
                throw BizException.conflict("该售后申请已被其他客服处理，请刷新后重试");
            }
            recordApproval(application.getId(), "APPROVE", operator, approveRemark);
            auditService.log("AFTERSALES_APPROVE", "AFTERSALES", application.getApplicationNo(),
                    "换货申请审核通过");
        }
        return viewOf(require(applicationId));
    }

    @Transactional
    public AftersalesApplicationView reject(Long applicationId, String remark, AuthPrincipal operator) {
        if (isBlank(remark)) {
            throw BizException.badRequest("拒绝申请必须填写原因");
        }
        AftersalesApplication application = require(applicationId);
        if (!AftersalesStatus.PENDING.name().equals(application.getStatus())) {
            throw BizException.conflict("该售后申请已处理，当前状态：" + AftersalesStatus.labelOf(application.getStatus()));
        }
        LocalDateTime now = LocalDateTime.now();
        int rows = applicationMapper.updateStatus(application.getId(), AftersalesStatus.PENDING.name(),
                AftersalesStatus.REJECTED.name(), remark.trim(), null, operator.id(), now, null, now);
        if (rows == 0) {
            throw BizException.conflict("该售后申请已被其他客服处理，请刷新后重试");
        }
        recordApproval(application.getId(), "REJECT", operator, "驳回申请：" + remark.trim());
        auditService.log("AFTERSALES_REJECT", "AFTERSALES", application.getApplicationNo(), "驳回申请：" + remark.trim());
        return viewOf(require(applicationId));
    }

    @Transactional
    public AftersalesApplicationView retryRefund(Long applicationId, AuthPrincipal operator) {
        AftersalesApplication application = require(applicationId);
        String status = application.getStatus();
        if (!AftersalesStatus.REFUND_FAILED.name().equals(status)) {
            throw BizException.conflict("当前售后状态为「" + AftersalesStatus.labelOf(status) + "」，无需重试退款");
        }
        Order order = orderMapper.findById(application.getOrderId());
        if (order == null) {
            throw BizException.notFound("关联订单不存在");
        }
        RefundRecord refund = refundRecordMapper.findByApplicationId(applicationId);
        if (refund == null) {
            throw BizException.conflict("退款记录不存在，无法重试");
        }
        if (!RefundStatus.FAILED.name().equals(refund.getStatus())) {
            throw BizException.conflict("退款记录不是失败状态，无法重试");
        }
        LocalDateTime now = LocalDateTime.now();
        int refundClaimed = refundRecordMapper.transitionStatus(refund.getId(), RefundStatus.FAILED.name(),
                RefundStatus.PROCESSING.name(), now);
        if (refundClaimed == 0) {
            throw BizException.conflict("该退款已被其他管理员领取重试，请刷新后重试");
        }
        int applicationClaimed = applicationMapper.updateStatus(application.getId(), AftersalesStatus.REFUND_FAILED.name(),
                AftersalesStatus.REFUNDING.name(), "退款重试处理中", application.getApprovedAmount(),
                application.getApproverId(), application.getApprovedAt(), application.getActiveKey(), now);
        if (applicationClaimed == 0) {
            throw BizException.conflict("该售后申请已被其他管理员处理，请刷新后重试");
        }
        application.setStatus(AftersalesStatus.REFUNDING.name());
        refund.setStatus(RefundStatus.PROCESSING.name());
        auditService.log("AFTERSALES_RETRY_REFUND", "AFTERSALES", application.getApplicationNo(),
                "重试退款，第 " + ((refund.getRetryCount() == null ? 0 : refund.getRetryCount()) + 1) + " 次");
        executeRefundInternal(application, refund, order);
        return viewOf(require(applicationId));
    }

    @Transactional
    public AftersalesApplicationView cancel(Long applicationId, AuthPrincipal principal) {
        AftersalesApplication application = require(applicationId);
        if (!application.getUserId().equals(principal.id()) && !principal.isAdmin()) {
            throw BizException.forbidden("无权操作该售后申请");
        }
        if (!AftersalesStatus.PENDING.name().equals(application.getStatus())) {
            throw BizException.conflict("当前状态为「" + AftersalesStatus.labelOf(application.getStatus()) + "」，不允许取消");
        }
        LocalDateTime now = LocalDateTime.now();
        int rows = applicationMapper.updateStatus(application.getId(), AftersalesStatus.PENDING.name(),
                AftersalesStatus.CANCELLED.name(), "用户取消申请", null, null, null, null, now);
        if (rows == 0) {
            throw BizException.conflict("该售后申请已被处理，无法取消");
        }
        recordApproval(application.getId(), "CANCEL", principal, "用户取消售后申请");
        auditService.log("AFTERSALES_CANCEL", "AFTERSALES", application.getApplicationNo(), "用户取消售后申请");
        return viewOf(require(applicationId));
    }

    // ------------------------------------------------------------------ refund execution

    private void executeRefundInternal(AftersalesApplication application, RefundRecord refund, Order order) {
        int retryCount = refund.getRetryCount() == null ? 0 : refund.getRetryCount();
        LocalDateTime now = LocalDateTime.now();
        String expectedStatus = application.getStatus();

        if (shouldSimulateFailure()) {
            String failReason = "支付渠道退款失败（模拟），请稍后重试";
            refundRecordMapper.updateResult(refund.getId(), RefundStatus.FAILED.name(), failReason, retryCount + 1,
                    null, null, now);
            int rows = applicationMapper.updateStatus(application.getId(), expectedStatus,
                    AftersalesStatus.REFUND_FAILED.name(), "退款失败：" + failReason, application.getApprovedAmount(),
                    application.getApproverId(), application.getApprovedAt(), application.getActiveKey(), now);
            if (rows == 0) {
                throw BizException.conflict("售后申请状态已变更，退款执行中止");
            }
            recordSystemApproval(application.getId(), "REFUND_FAIL", "第 " + (retryCount + 1) + " 次退款失败：" + failReason);
            auditService.log("AFTERSALES_REFUND_FAIL", "AFTERSALES", application.getApplicationNo(),
                    "退款失败（第 " + (retryCount + 1) + " 次）：" + failReason, "FAILURE");
            return;
        }

        BigDecimal remainingBeforeRefund = nz(order.getPayableAmount()).subtract(nz(order.getRefundedAmount()))
                .max(BigDecimal.ZERO).setScale(2, RoundingMode.HALF_UP);
        OrderStatus resultingOrderStatus = refund.getAmount().compareTo(remainingBeforeRefund) >= 0
                ? OrderStatus.REFUNDED : statusBeforeRefund(order);
        // Only a full refund closes the order; partial refunds restore its previous paid/shipping state.
        orderService.transition(order, resultingOrderStatus,
                "售后退款成功，退款金额 ¥" + refund.getAmount()
                        + (resultingOrderStatus == OrderStatus.REFUNDED ? "，订单已全额退款" : "，订单仍有未退款金额"));
        String txnNo = "PAY" + now.format(NO_FORMAT) + randomSuffix();
        refundRecordMapper.updateResult(refund.getId(), RefundStatus.SUCCESS.name(), null, retryCount, txnNo, now, now);
        int rows = applicationMapper.updateStatus(application.getId(), expectedStatus,
                AftersalesStatus.REFUNDED.name(), "退款成功，退款金额 ¥" + refund.getAmount() + "，原路退回",
                application.getApprovedAmount(), application.getApproverId(), application.getApprovedAt(), null, now);
        if (rows == 0) {
            throw BizException.conflict("售后申请状态已变更，退款执行中止");
        }
        orderService.addRefundedAmount(order.getId(), refund.getAmount());
        recordSystemApproval(application.getId(), "REFUND_SUCCESS",
                "第 " + (retryCount + 1) + " 次退款成功，渠道流水号 " + txnNo);
        auditService.log("AFTERSALES_REFUND_SUCCESS", "AFTERSALES", application.getApplicationNo(),
                "退款成功，金额 ¥" + refund.getAmount() + "，渠道流水号 " + txnNo);
    }

    private OrderStatus statusBeforeRefund(Order order) {
        if (order.getCompleteTime() != null) {
            return OrderStatus.COMPLETED;
        }
        if (order.getShipTime() != null) {
            return OrderStatus.SHIPPED;
        }
        return OrderStatus.PAID;
    }

    private boolean shouldSimulateFailure() {
        int configured = properties.getAftersales().getSimulateFailureCount();
        remainingSimulatedFailures.compareAndSet(-1, configured);
        if (configured <= 0) {
            return false;
        }
        return remainingSimulatedFailures.getAndUpdate(v -> v > 0 ? v - 1 : 0) > 0;
    }

    // ------------------------------------------------------------------ queries

    public PageResult<AftersalesApplicationView> list(Long userId, String status, int page, int size) {
        int p = Math.max(page, 1);
        int s = Math.min(Math.max(size, 1), 100);
        String normalized = normalizeStatus(status);
        long total = applicationMapper.countPage(userId, normalized);
        List<AftersalesApplicationView> records = applicationMapper.selectPage(userId, normalized, (p - 1) * s, s)
                .stream().map(this::viewOf).toList();
        return PageResult.of(records, total, p, s);
    }

    public AftersalesApplicationView detail(Long applicationId, AuthPrincipal principal) {
        AftersalesApplication application = require(applicationId);
        if (!principal.isStaff() && !application.getUserId().equals(principal.id())) {
            throw BizException.notFound("售后申请不存在");
        }
        return viewOf(application);
    }

    public AftersalesApplication findActiveByOrderNo(String orderNo, Long userId) {
        Order order = orderMapper.findByOrderNoAndUserId(orderNo, userId);
        return order == null ? null : applicationMapper.findActiveByOrderId(order.getId());
    }

    public List<AftersalesApplication> findByOrderId(Long orderId) {
        return applicationMapper.findByOrderId(orderId);
    }

    public AftersalesApplication require(Long applicationId) {
        AftersalesApplication application = applicationMapper.findById(applicationId);
        if (application == null) {
            throw BizException.notFound("售后申请不存在");
        }
        return application;
    }

    public AftersalesApplicationView viewOf(AftersalesApplication application) {
        Order order = orderMapper.findById(application.getOrderId());
        String orderStatus = order == null ? null : order.getStatus();
        String orderStatusLabel = null;
        if (orderStatus != null) {
            try {
                orderStatusLabel = OrderStatus.parse(orderStatus).label();
            } catch (Exception e) {
                orderStatusLabel = orderStatus;
            }
        }
        RefundRecord refund = refundRecordMapper.findByApplicationId(application.getId());
        List<ApprovalRecordView> approvals = approvalRecordMapper.findByApplicationId(application.getId())
                .stream().map(ApprovalRecordView::from).toList();
        return new AftersalesApplicationView(
                application.getId(), application.getApplicationNo(), application.getOrderId(), application.getOrderNo(),
                orderStatus, orderStatusLabel, application.getUserId(), application.getType(),
                AftersalesType.labelOf(application.getType()), application.getReason(), application.getDescription(),
                application.getStatus(), AftersalesStatus.labelOf(application.getStatus()),
                application.getRequestedAmount(), application.getEligibleAmount(), application.getApprovedAmount(),
                application.getStatusReason(), application.getApproverId(), application.getApprovedAt(),
                application.getCreatedAt(), application.getUpdatedAt(), RefundView.from(refund), approvals);
    }

    // ------------------------------------------------------------------ helpers

    private void recordApproval(Long applicationId, String action, AuthPrincipal operator, String remark) {
        String name = operator.displayName() == null || operator.displayName().isBlank()
                ? operator.username() : operator.displayName();
        approvalRecordMapper.insert(ApprovalRecord.builder()
                .applicationId(applicationId)
                .action(action)
                .operatorId(operator.id())
                .operatorName(name)
                .operatorRole(operator.role())
                .remark(remark)
                .createdAt(LocalDateTime.now())
                .build());
    }

    private void recordSystemApproval(Long applicationId, String action, String remark) {
        approvalRecordMapper.insert(ApprovalRecord.builder()
                .applicationId(applicationId)
                .action(action)
                .operatorId(0L)
                .operatorName("系统")
                .operatorRole(SYSTEM_OPERATOR)
                .remark(remark)
                .createdAt(LocalDateTime.now())
                .build());
    }

    private String normalizeStatus(String status) {
        if (isBlank(status)) {
            return null;
        }
        String upper = status.trim().toUpperCase(Locale.ROOT);
        try {
            return AftersalesStatus.valueOf(upper).name();
        } catch (IllegalArgumentException e) {
            throw BizException.badRequest("未知的售后状态: " + status);
        }
    }

    private String generateNo(String prefix) {
        return prefix + LocalDateTime.now().format(NO_FORMAT) + randomSuffix();
    }

    private String randomSuffix() {
        return String.format("%04d", ThreadLocalRandom.current().nextInt(10000));
    }

    @SafeVarargs
    private static <T> T firstNonNull(T... values) {
        for (T value : values) {
            if (value != null) {
                return value;
            }
        }
        return null;
    }

    private static BigDecimal nz(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String firstNonBlank(String a, String b) {
        if (!isBlank(a)) {
            return a.trim();
        }
        if (!isBlank(b)) {
            return b.trim();
        }
        return null;
    }

    private static String activeKeyFor(Long orderId) {
        return "order-" + orderId;
    }
}
