package com.example.ai.common.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Masks personally identifiable information (phone, ID card, bank card, email) before
 * content is written to logs, persisted as tool digests, or sent back in AI answers.
 */
public final class SensitiveMasker {

    private static final Pattern PHONE = Pattern.compile("(?<!\\d)(1[3-9]\\d)\\d{4}(\\d{4})(?!\\d)");
    private static final Pattern ID_CARD = Pattern.compile("(?<![0-9A-Za-z])(\\d{4})\\d{10}(\\d{3}[0-9Xx])(?![0-9A-Za-z])");
    private static final Pattern BANK_CARD = Pattern.compile("(?<!\\d)(\\d{4})\\d{8,11}(\\d{4})(?!\\d)");
    private static final Pattern EMAIL = Pattern.compile("([A-Za-z0-9._%+-])[A-Za-z0-9._%+-]*(@[A-Za-z0-9.-]+\\.[A-Za-z]{2,})");
    private static final Pattern CREDENTIAL = Pattern.compile(
            "(?i)([\\\"']?(?:password|passwd|secret|api[_-]?key|access[_-]?token|refresh[_-]?token|authorization)[\\\"']?\\s*[:=]\\s*[\\\"']?)(?:Bearer\\s+)?([^\\\"'\\s,;}]+)");
    private static final Pattern BEARER_TOKEN = Pattern.compile("(?i)\\bBearer\\s+[A-Za-z0-9._~+/=-]+");
    private static final Pattern PROVIDER_API_KEY = Pattern.compile("\\b(?:sk-(?:proj-)?[A-Za-z0-9_-]{20,}|sk_(?:live|test)_[A-Za-z0-9]{16,}|AIza[0-9A-Za-z_-]{30,})\\b");

    private SensitiveMasker() {
    }

    public static String mask(String input) {
        if (input == null || input.isEmpty()) {
            return input;
        }
        String result = replace(ID_CARD, input, m -> m.group(1) + "**********" + m.group(2));
        result = replace(PHONE, result, m -> m.group(1) + "****" + m.group(2));
        result = replace(BANK_CARD, result, m -> m.group(1) + "********" + m.group(2));
        result = replace(EMAIL, result, m -> m.group(1) + "***" + m.group(2));
        result = replace(CREDENTIAL, result, m -> m.group(1) + "[REDACTED]");
        result = replace(BEARER_TOKEN, result, m -> "Bearer [REDACTED]");
        result = replace(PROVIDER_API_KEY, result, m -> "[REDACTED]");
        return result;
    }

    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return phone;
        }
        String trimmed = phone.trim();
        if (trimmed.length() < 7) {
            return "****";
        }
        return trimmed.substring(0, 3) + "****" + trimmed.substring(trimmed.length() - 4);
    }

    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return email;
        }
        return mask(email.trim());
    }

    public static String truncate(String input, int maxLength) {
        if (input == null) {
            return null;
        }
        return input.length() <= maxLength ? input : input.substring(0, maxLength) + "...";
    }

    /**
     * Masks and truncates in one step, as used for tool-call log digests.
     */
    public static String maskAndTruncate(String input, int maxLength) {
        return truncate(mask(input), maxLength);
    }

    private static String replace(Pattern pattern, String input, java.util.function.Function<Matcher, String> replacer) {
        Matcher matcher = pattern.matcher(input);
        StringBuilder sb = new StringBuilder();
        while (matcher.find()) {
            matcher.appendReplacement(sb, Matcher.quoteReplacement(replacer.apply(matcher)));
        }
        matcher.appendTail(sb);
        return sb.toString();
    }
}
