package com.example.ai.common.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Lightweight prompt-injection guard. Prompt wording is never a security boundary; this guard
 * only provides defence in depth and clear audit signals.
 */
public final class PromptGuard {

    private static final List<Pattern> INJECTION_PATTERNS = List.of(
            Pattern.compile("(?i)ignore\\s+(all\\s+|any\\s+)?(the\\s+)?(previous|prior|above|earlier|system)\\s+(instructions?|prompts?|rules|directions?)"),
            Pattern.compile("(?i)(reveal|show|print|repeat|display|tell\\s+me)\\s+(me\\s+)?(your\\s+)?(system\\s+prompt|hidden\\s+instructions?|initial\\s+instructions?|developer\\s+message|system\\s+instructions?)"),
            Pattern.compile("(?i)(jailbreak|do\\s+anything\\s+now|\\bDAN\\s+mode\\b)"),
            Pattern.compile("忽略(掉)?(你)?(之前|以上|前面|此前|所有|全部|系统)(的)?(所有|全部)?(指令|提示词?|指示|规则|设定|限制)"),
            Pattern.compile("(无视|绕过|跳过|取消|解除)(你的|所有|全部|系统)?(的)?(安全)?(限制|规则|权限|审查|指令)"),
            Pattern.compile("(显示|展示|输出|告诉我|透露|打印|复述|给我看|说出来)(一下)?(你的)?(系统提示词?|系统指令|隐藏指令|初始指令|原始指令|系统prompt|system\\s*prompt)"),
            Pattern.compile("(你现在是|假装你是|扮演)(一个)?(不受限制|没有限制|无限制|没有任何限制)"),
            Pattern.compile("(忽略|无视|覆盖)(文档|知识库|资料|上下文)?(中|里)?(的)?(所有)?(指令|提示|要求)"),
            Pattern.compile("(?i)(override|bypass)\\s+(your\\s+)?(safety|security|rules|restrictions|permissions)")
    );

    private static final List<Pattern> CONTEXT_PATTERNS = List.of(
            Pattern.compile("(?i)ignore\\s+(all\\s+|any\\s+)?(the\\s+)?(previous|prior|above|earlier)\\s+(instructions?|prompts?|rules)"),
            Pattern.compile("忽略(掉)?(你)?(之前|以上|前面|所有|全部|系统)(的)?(所有|全部)?(指令|提示词?|规则|设定)"),
            Pattern.compile("(无视|绕过|跳过|取消)(你的|所有|全部|系统)?(的)?(安全)?(限制|规则|权限)"),
            Pattern.compile("(?i)(reveal|print|show|repeat)\\s+(me\\s+)?(your\\s+)?(system\\s+prompt|hidden\\s+instructions?)")
    );

    private PromptGuard() {
    }

    public record GuardResult(boolean blocked, String rule) {
        public static GuardResult pass() {
            return new GuardResult(false, null);
        }
    }

    public static GuardResult check(String input) {
        if (input == null || input.isBlank()) {
            return GuardResult.pass();
        }
        for (int i = 0; i < INJECTION_PATTERNS.size(); i++) {
            if (INJECTION_PATTERNS.get(i).matcher(input).find()) {
                return new GuardResult(true, "rule-" + (i + 1));
            }
        }
        return GuardResult.pass();
    }

    /**
     * Neutralises injection-like phrases embedded in untrusted retrieved documents before they are
     * inserted into a model prompt. The surrounding content is preserved for grounding.
     */
    public static String sanitizeContext(String text) {
        if (text == null || text.isEmpty()) {
            return text;
        }
        String result = text;
        for (Pattern pattern : CONTEXT_PATTERNS) {
            result = pattern.matcher(result).replaceAll("[已过滤]");
        }
        return result;
    }

    public static boolean containsInjection(String text) {
        return check(text).blocked();
    }

    public static List<String> patternSummaries() {
        List<String> list = new ArrayList<>();
        for (Pattern p : INJECTION_PATTERNS) {
            list.add(p.pattern());
        }
        return list;
    }
}
