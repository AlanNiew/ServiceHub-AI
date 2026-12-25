package com.example.ai.tool;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Validates and normalizes raw tool arguments against hand-written rules that mirror
 * {@link ToolRegistry} schemas. Validation is enforced server-side and never trusts the LLM.
 */
@Component
public class ToolArgsValidator {

    private static final Pattern ORDER_NO = Pattern.compile("^SO[0-9]{8,20}$");
    private static final Pattern TRACKING_NO = Pattern.compile("^SF[0-9]{8,20}$");
    private static final Pattern ORDER_OR_TRACKING = Pattern.compile("^(SO|SF)[0-9]{8,20}$");
    private static final Pattern APPLICATION_NO = Pattern.compile("^AS[0-9]{8,20}$");
    private static final Set<String> TYPES = Set.of("REFUND_ONLY", "RETURN_REFUND", "EXCHANGE");
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000");

    /**
     * @return normalized argument map (only validated keys, trimmed / upper-cased)
     * @throws ToolValidationException with code INVALID_ARGUMENT when anything is off
     */
    public Map<String, Object> validate(String toolName, Map<String, Object> raw) {
        Map<String, Object> args = raw == null ? Map.of() : raw;
        return switch (toolName) {
            case ToolNames.QUERY_ORDER -> validateQueryOrder(args);
            case ToolNames.QUERY_LOGISTICS -> validateQueryLogistics(args);
            case ToolNames.SEARCH_KNOWLEDGE -> validateSearchKnowledge(args);
            case ToolNames.CHECK_REFUND_ELIGIBILITY -> validateEligibility(args);
            case ToolNames.CREATE_REFUND_APPLICATION -> validateCreateRefund(args);
            case ToolNames.QUERY_AFTER_SALES -> validateQueryAfterSales(args);
            case ToolNames.LIST_PENDING_AFTER_SALES -> validateListPending(args);
            case ToolNames.APPROVE_AFTER_SALES -> validateReview(args, true);
            case ToolNames.REJECT_AFTER_SALES -> validateReview(args, false);
            default -> throw new ToolValidationException("TOOL_NOT_FOUND", "不支持的工具: " + toolName);
        };
    }

    /**
     * Best-effort validation for audit/display purposes: returns normalized args when valid,
     * otherwise the raw parsed map (never throws).
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> validateQuietly(String toolName, String rawArgsJson) {
        Map<String, Object> raw = Map.of();
        if (rawArgsJson != null && !rawArgsJson.isBlank()) {
            try {
                Map<String, Object> parsed = com.example.ai.common.util.JsonUtils.toMap(rawArgsJson);
                if (parsed != null) {
                    raw = parsed;
                }
            } catch (Exception ignored) {
            }
        }
        try {
            return validate(toolName, raw);
        } catch (RuntimeException e) {
            return raw;
        }
    }

    private Map<String, Object> validateQueryOrder(Map<String, Object> raw) {
        rejectUnknown(raw, Set.of("orderNo", "limit"));
        Map<String, Object> out = new LinkedHashMap<>();
        String orderNo = optionalString(raw, "orderNo", 32);
        if (orderNo != null) {
            requirePattern("orderNo", orderNo, ORDER_NO, "订单号格式不正确，应以 SO 开头后接 8-20 位数字");
            out.put("orderNo", orderNo.toUpperCase());
        }
        out.put("limit", optionalInt(raw, "limit", 5, 1, 10));
        return out;
    }

    private Map<String, Object> validateQueryLogistics(Map<String, Object> raw) {
        rejectUnknown(raw, Set.of("orderNoOrTracking"));
        Map<String, Object> out = new LinkedHashMap<>();
        String value = requiredString(raw, "orderNoOrTracking", 32);
        requirePattern("orderNoOrTracking", value, ORDER_OR_TRACKING, "订单号/运单号格式不正确，应以 SO 或 SF 开头后接 8-20 位数字");
        out.put("orderNoOrTracking", value.toUpperCase());
        return out;
    }

    private Map<String, Object> validateSearchKnowledge(Map<String, Object> raw) {
        rejectUnknown(raw, Set.of("query", "topK"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("query", requiredString(raw, "query", 200));
        out.put("topK", optionalInt(raw, "topK", 5, 1, 10));
        return out;
    }

    private Map<String, Object> validateEligibility(Map<String, Object> raw) {
        rejectUnknown(raw, Set.of("orderNo", "type"));
        Map<String, Object> out = new LinkedHashMap<>();
        String orderNo = requiredString(raw, "orderNo", 32);
        requirePattern("orderNo", orderNo, ORDER_NO, "订单号格式不正确，应以 SO 开头后接 8-20 位数字");
        out.put("orderNo", orderNo.toUpperCase());
        out.put("type", normalizeType(raw.get("type"), true));
        return out;
    }

    private Map<String, Object> validateCreateRefund(Map<String, Object> raw) {
        rejectUnknown(raw, Set.of("orderNo", "type", "reason", "requestedAmount"));
        Map<String, Object> out = new LinkedHashMap<>();
        String orderNo = requiredString(raw, "orderNo", 32);
        requirePattern("orderNo", orderNo, ORDER_NO, "订单号格式不正确，应以 SO 开头后接 8-20 位数字");
        out.put("orderNo", orderNo.toUpperCase());
        out.put("type", normalizeType(raw.get("type"), false));
        String reason = optionalString(raw, "reason", 120);
        out.put("reason", reason == null ? "用户申请售后" : reason);
        Object amount = raw.get("requestedAmount");
        if (amount != null && !String.valueOf(amount).isBlank()) {
            out.put("requestedAmount", parseAmount(amount));
        }
        return out;
    }

    private Map<String, Object> validateQueryAfterSales(Map<String, Object> raw) {
        rejectUnknown(raw, Set.of("applicationNo", "orderNo", "limit"));
        Map<String, Object> out = new LinkedHashMap<>();
        String applicationNo = optionalString(raw, "applicationNo", 32);
        if (applicationNo != null) {
            requirePattern("applicationNo", applicationNo, APPLICATION_NO, "售后申请编号格式不正确，应以 AS 开头后接 8-20 位数字");
            out.put("applicationNo", applicationNo.toUpperCase());
        }
        String orderNo = optionalString(raw, "orderNo", 32);
        if (orderNo != null) {
            requirePattern("orderNo", orderNo, ORDER_NO, "订单号格式不正确，应以 SO 开头后接 8-20 位数字");
            out.put("orderNo", orderNo.toUpperCase());
        }
        out.put("limit", optionalInt(raw, "limit", 5, 1, 10));
        return out;
    }

    private Map<String, Object> validateListPending(Map<String, Object> raw) {
        rejectUnknown(raw, Set.of("limit"));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("limit", optionalInt(raw, "limit", 10, 1, 20));
        return out;
    }

    private Map<String, Object> validateReview(Map<String, Object> raw, boolean withRemark) {
        rejectUnknown(raw, Set.of("applicationNo", "remark"));
        Map<String, Object> out = new LinkedHashMap<>();
        String applicationNo = requiredString(raw, "applicationNo", 32);
        requirePattern("applicationNo", applicationNo, APPLICATION_NO, "售后申请编号格式不正确，应以 AS 开头后接 8-20 位数字");
        out.put("applicationNo", applicationNo.toUpperCase());
        if (withRemark) {
            String remark = optionalString(raw, "remark", 200);
            out.put("remark", remark == null ? "客服审核通过" : remark);
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    private static void rejectUnknown(Map<String, Object> raw, Set<String> allowed) {
        for (String key : raw.keySet()) {
            if (!allowed.contains(key)) {
                throw new ToolValidationException("INVALID_ARGUMENT", "不支持的参数: " + key);
            }
        }
    }

    private static String requiredString(Map<String, Object> raw, String key, int maxLength) {
        Object value = raw.get(key);
        if (value == null || String.valueOf(value).isBlank()) {
            throw new ToolValidationException("INVALID_ARGUMENT", "缺少必填参数: " + key);
        }
        String text = String.valueOf(value).trim();
        if (text.length() > maxLength) {
            throw new ToolValidationException("INVALID_ARGUMENT", "参数过长: " + key);
        }
        return text;
    }

    private static String optionalString(Map<String, Object> raw, String key, int maxLength) {
        Object value = raw.get(key);
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        if (text.isEmpty()) {
            return null;
        }
        if (text.length() > maxLength) {
            throw new ToolValidationException("INVALID_ARGUMENT", "参数过长: " + key);
        }
        return text;
    }

    private static int optionalInt(Map<String, Object> raw, String key, int defaultValue, int min, int max) {
        Object value = raw.get(key);
        if (value == null || String.valueOf(value).isBlank()) {
            return defaultValue;
        }
        int parsed;
        if (value instanceof Number number) {
            double d = number.doubleValue();
            if (d != Math.rint(d)) {
                throw new ToolValidationException("INVALID_ARGUMENT", "参数 " + key + " 必须为整数");
            }
            parsed = number.intValue();
        } else {
            try {
                parsed = Integer.parseInt(String.valueOf(value).trim());
            } catch (NumberFormatException e) {
                throw new ToolValidationException("INVALID_ARGUMENT", "参数 " + key + " 必须为整数");
            }
        }
        if (parsed < min || parsed > max) {
            throw new ToolValidationException("INVALID_ARGUMENT", "参数 " + key + " 超出范围 [" + min + ", " + max + "]");
        }
        return parsed;
    }

    private static String normalizeType(Object value, boolean defaultValueWhenMissing) {
        if (value == null || String.valueOf(value).isBlank()) {
            if (defaultValueWhenMissing) {
                return "REFUND_ONLY";
            }
            throw new ToolValidationException("INVALID_ARGUMENT", "缺少必填参数: type");
        }
        String type = String.valueOf(value).trim().toUpperCase();
        if (!TYPES.contains(type)) {
            throw new ToolValidationException("INVALID_ARGUMENT", "不支持的售后类型: " + value + "（可选 REFUND_ONLY / RETURN_REFUND / EXCHANGE）");
        }
        return type;
    }

    private static BigDecimal parseAmount(Object value) {
        BigDecimal amount;
        try {
            amount = new BigDecimal(String.valueOf(value).trim());
        } catch (NumberFormatException e) {
            throw new ToolValidationException("INVALID_ARGUMENT", "requestedAmount 必须为数字");
        }
        if (amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new ToolValidationException("INVALID_ARGUMENT", "退款金额必须大于 0");
        }
        if (amount.compareTo(MAX_AMOUNT) > 0) {
            throw new ToolValidationException("INVALID_ARGUMENT", "退款金额超出上限");
        }
        if (amount.stripTrailingZeros().scale() > 2) {
            throw new ToolValidationException("INVALID_ARGUMENT", "退款金额最多两位小数");
        }
        return amount.setScale(2, RoundingMode.HALF_UP);
    }

    private static void requirePattern(String key, String value, Pattern pattern, String message) {
        if (!StringUtils.hasText(value) || !pattern.matcher(value).matches()) {
            throw new ToolValidationException("INVALID_ARGUMENT", message + "（" + key + "=" + value + "）");
        }
    }
}
