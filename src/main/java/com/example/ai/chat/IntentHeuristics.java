package com.example.ai.chat;

import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Deterministic Chinese intent rules. Used by the local LLM engine and as a fallback
 * when the remote model fails to produce a structured intent result.
 */
public final class IntentHeuristics {

    private static final Pattern ORDER_NO = Pattern.compile("(?i)SO\\d{8,}");
    private static final Pattern TRACKING_NO = Pattern.compile("(?i)SF\\d{8,}");

    private static final List<String> CONFIRM_WORDS = List.of(
            "确认", "确定", "确认提交", "确认申请", "确认无误", "同意", "同意提交", "好的", "好", "可以", "没问题",
            "是的", "提交", "是", "嗯", "嗯嗯", "行", "yes", "ok", "okay", "确认吧", "提交吧", "同意吧", "就这样", "对");
    private static final Pattern CONFIRM_PATTERN = Pattern.compile("^(好的?|可以|没问题|是的|对|嗯|行)?[,，\\s]*(确认|确定|提交|同意|申请|继续)(提交|申请|吧)?$");
    private static final List<String> CANCEL_WORDS = List.of(
            "取消", "取消申请", "取消退款", "取消吧", "取消操作", "算了", "不用了", "不要了", "不申请了", "放弃", "不了",
            "不退了", "不换了", "先不申请了", "不用", "no", "取消掉", "不用申请了", "先不了", "不提交了");
    private static final Pattern CANCEL_PREFIX = Pattern.compile("^(算了|不用了|不要了|不申请了|取消申请|取消退款|取消操作|取消吧|放弃|不退了|不换了|先不申请了|先不了|不提交了).*$");

    private static final List<String> GREETING_WORDS = List.of("你好", "您好", "hi", "hello", "嗨", "在吗", "早上好", "晚上好", "下午好", "谢谢", "感谢", "多谢");
    private static final List<String> HUMAN_WORDS = List.of("人工", "转人工", "真人", "客服电话", "投诉", "举报", "找经理", "找主管");
    private static final List<String> AFTER_SALES_WORDS = List.of("退款", "退货", "换货", "售后", "退钱", "退单");
    private static final List<String> STRONG_KNOWLEDGE_WORDS = List.of(
            "怎么", "如何", "怎样", "流程", "条件", "规则", "政策", "规定", "标准", "时限", "多久", "几天", "多长时间",
            "多少天", "多少小时", "费用", "手续费", "保修", "是什么", "什么是", "什么意思", "需要什么", "哪些", "范围",
            "限制", "时间", "可以吗", "能不能", "是否能", "能退吗", "能换吗", "能开吗", "支持", "怎么办", "到账", "谁出", "谁承担");
    private static final List<String> POLICY_TOPIC_WORDS = List.of(
            "退款", "退货", "换货", "售后", "价保", "保价", "发票", "运费", "保修", "维修", "配送", "签收", "验货",
            "优惠券", "积分", "会员", "支付", "到账", "无理由", "三包", "质量问题", "破损", "漏发", "错发");
    private static final List<String> ACTION_WORDS = List.of("我要", "想退", "想换", "要退", "要换", "帮我", "给我", "申请", "提交", "办理", "发起", "给我退");
    private static final List<String> LOGISTICS_WORDS = List.of("物流", "快递", "到哪", "签收", "配送", "运单", "包裹", "轨迹", "发出", "派送", "揽收");
    private static final List<String> ORDER_WORDS = List.of("订单", "单号", "查单", "我的单", "什么时候发货", "发货", "没发", "催发货", "买了什么");
    private static final Pattern SOFT_QUESTION = Pattern.compile(".*(吗|么|嘛|？|\\?).*");
    private static final Pattern ORDER_TOPIC_WORDS = Pattern.compile(".*(订单|物流|快递|退款|退货|换货|售后|发货|政策|发票|保修|运费|人工).*");

    private IntentHeuristics() {
    }

    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    public static String stripPunctuation(String text) {
        return normalize(text).replaceAll("[\\p{Punct}，。！？、；：“”‘’（）《》【】…—～\\s]", "");
    }

    public static boolean isPureConfirm(String raw) {
        String compact = stripPunctuation(raw);
        if (compact.isEmpty()) {
            return false;
        }
        if (CONFIRM_WORDS.contains(compact)) {
            return true;
        }
        return CONFIRM_PATTERN.matcher(normalize(raw).replaceAll("[。！!.\\s]+$", "")).matches();
    }

    public static boolean isPureCancel(String raw) {
        String compact = stripPunctuation(raw);
        if (compact.isEmpty() || compact.contains("订单") || compact.contains("物流") || compact.contains("查询")) {
            return false;
        }
        if (CANCEL_WORDS.contains(compact)) {
            return true;
        }
        return CANCEL_PREFIX.matcher(normalize(raw)).matches();
    }

    public static IntentResult classify(String raw) {
        return classify(raw, null);
    }

    public static IntentResult classify(String raw, String lastIntent) {
        String text = normalize(raw);
        String compact = stripPunctuation(raw);
        if (compact.isEmpty()) {
            return new IntentResult(IntentResult.UNKNOWN, 0.2, "empty");
        }
        boolean hasOrderNo = ORDER_NO.matcher(text).find();
        boolean hasTrackingNo = TRACKING_NO.matcher(text).find();
        boolean hasAfterSales = containsAny(text, AFTER_SALES_WORDS);
        boolean hasPolicyTopic = containsAny(text, POLICY_TOPIC_WORDS) || hasAfterSales;
        boolean strongKnowledge = containsAny(text, STRONG_KNOWLEDGE_WORDS);
        boolean action = containsAny(text, ACTION_WORDS);
        boolean softQuestion = SOFT_QUESTION.matcher(text).matches();
        boolean human = containsAny(text, HUMAN_WORDS);

        if (isPureConfirm(raw)) {
            return new IntentResult(IntentResult.CONFIRM, 0.98, "pure confirmation");
        }
        if (isPureCancel(raw)) {
            return new IntentResult(IntentResult.CANCEL, 0.98, "pure cancellation");
        }
        if (human) {
            return new IntentResult(IntentResult.HUMAN_SERVICE, 0.95, "human service keyword");
        }
        // Greeting only when no business topic is mentioned
        if (containsAny(text, GREETING_WORDS) && !ORDER_TOPIC_WORDS.matcher(text).matches() && !hasOrderNo && !hasTrackingNo) {
            return new IntentResult(IntentResult.GREETING, 0.95, "greeting");
        }
        // Explicit after-sales action request (not a policy question)
        if (hasAfterSales && action && !strongKnowledge) {
            return new IntentResult(IntentResult.REFUND_REQUEST, 0.9, "after-sales action request");
        }
        // Policy / knowledge question
        if (hasPolicyTopic && (strongKnowledge || softQuestion) && !(action && !strongKnowledge)) {
            return new IntentResult(IntentResult.KNOWLEDGE, 0.9, "policy question");
        }
        if (strongKnowledge && !hasOrderNo && !containsAny(text, LOGISTICS_WORDS) && !containsAny(text, ORDER_WORDS)) {
            return new IntentResult(IntentResult.KNOWLEDGE, 0.75, "how/what question");
        }
        // Order & logistics
        boolean logistics = containsAny(text, LOGISTICS_WORDS);
        boolean order = containsAny(text, ORDER_WORDS) || text.contains("取消订单");
        if (logistics) {
            return new IntentResult(IntentResult.LOGISTICS_QUERY, 0.9, "logistics keyword");
        }
        if (order) {
            if (hasOrderNo && lastIntent != null && (IntentResult.LOGISTICS_QUERY.equals(lastIntent) || IntentResult.REFUND_REQUEST.equals(lastIntent))) {
                return new IntentResult(firstNonBlank(lastIntent, IntentResult.ORDER_QUERY), 0.7, "order number follow-up");
            }
            return new IntentResult(IntentResult.ORDER_QUERY, 0.9, "order keyword");
        }
        if (hasAfterSales) {
            if (hasOrderNo && lastIntent != null && IntentResult.LOGISTICS_QUERY.equals(lastIntent)) {
                return new IntentResult(IntentResult.LOGISTICS_QUERY, 0.7, "follow-up");
            }
            return new IntentResult(IntentResult.REFUND_REQUEST, 0.85, "after-sales keyword");
        }
        if (hasOrderNo || hasTrackingNo) {
            if (lastIntent != null && (IntentResult.LOGISTICS_QUERY.equals(lastIntent) || IntentResult.REFUND_REQUEST.equals(lastIntent)
                    || IntentResult.ORDER_QUERY.equals(lastIntent))) {
                return new IntentResult(lastIntent, 0.75, "identifier follow-up");
            }
            return new IntentResult(hasTrackingNo ? IntentResult.LOGISTICS_QUERY : IntentResult.ORDER_QUERY, 0.7, "identifier only");
        }
        // Short follow-ups inherit last intent
        if (lastIntent != null && compact.length() <= 8 && !IntentResult.CONFIRM.equals(lastIntent) && !IntentResult.CANCEL.equals(lastIntent)) {
            return new IntentResult(lastIntent, 0.55, "short follow-up inherits last intent");
        }
        return new IntentResult(IntentResult.UNKNOWN, 0.5, "no rule matched");
    }

    public static String extractOrderNo(String raw) {
        if (raw == null) {
            return null;
        }
        var m = ORDER_NO.matcher(raw);
        return m.find() ? m.group().toUpperCase(Locale.ROOT) : null;
    }

    public static String extractTrackingNo(String raw) {
        if (raw == null) {
            return null;
        }
        var m = TRACKING_NO.matcher(raw);
        return m.find() ? m.group().toUpperCase(Locale.ROOT) : null;
    }

    public static String extractAfterSalesType(String raw) {
        String text = raw == null ? "" : raw;
        if (text.contains("换货") || text.contains("换一个") || text.contains("换新")) {
            return "EXCHANGE";
        }
        if (text.contains("退货")) {
            return "RETURN_REFUND";
        }
        return "REFUND_ONLY";
    }

    private static boolean containsAny(String text, List<String> words) {
        for (String w : words) {
            if (text.contains(w)) {
                return true;
            }
        }
        return false;
    }

    private static String firstNonBlank(String a, String b) {
        return a != null && !a.isBlank() ? a : b;
    }
}
