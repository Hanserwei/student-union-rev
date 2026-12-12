package com.studentunion.telegrambot.handler;

import java.util.Objects;
import java.util.regex.Pattern;

import com.studentunion.shared.error.ConflictException;

/** 处理器共用的纯文本长度约束和安全插值。转义仅用于消息正文，不能代替 URL 校验。 */
public final class BotTextFormatter {
    private static final String MARKDOWN_RESERVED = "\\_*[]()~`>#+-=|{}.!";

    private static final Pattern COPYABLE = Pattern.compile(
            "(?i)\\b(?:[a-f0-9]{8}-(?:[a-f0-9]{4}-){3}[a-f0-9]{12}|"
                    + "[0-9]{4}-[0-9]{2}-[0-9]{2}(?:T[0-9:.]+Z)?)\\b|"
                    + "[\\p{L}\\p{N}_.-]{3,32}(?=（[a-f0-9]{8}-)");

    private BotTextFormatter() {}

    /** 先整体转义旧有纯文字回执，再加受控标签，任何输入都不能注入 Telegram HTML。 */
    public static String plainCard(String text) {
        String escaped = escapeHtml(text);
        int end = escaped.indexOf('\n');
        String title = end < 0 ? escaped : escaped.substring(0, end);
        String body = end < 0 ? "" : escaped.substring(end);
        // Telegram 的 code 不能与加粗标签嵌套。标题中出现编号时，分别包裹前后的静态文字。
        String[] parts = COPYABLE.splitWithDelimiters(title, -1);
        var html = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].isBlank()) {
                html.append(parts[i]);
            } else if (i % 2 == 0) {
                html.append("<b>").append(parts[i]).append("</b>");
            } else {
                html.append("<code>").append(parts[i]).append("</code>");
            }
        }
        return html.append(COPYABLE.matcher(body).replaceAll("<code>$0</code>")).toString();
    }

    /** 可复制的单行标识，先按业务口径脱敏后再传入。 */
    public static String code(String value) {
        return "<code>" + escapeHtml(value) + "</code>";
    }

    /**
     * 按 Unicode 码点截断，省略号计入总长，避免拆开代理项。
     * @throws IllegalArgumentException 长度上限非正
     */
    public static String truncate(String text, int limit) {
        if (limit < 1) {
            throw new IllegalArgumentException("消息长度上限必须为正数");
        }
        return text.codePointCount(0, text.length()) <= limit
                ? text
                : text.substring(0, text.offsetByCodePoints(0, limit - 1)) + "…";
    }

    /** 对 Telegram MarkdownV2 普通正文里的动态内容转义。 */
    public static String escapeMarkdown(String text) {
        StringBuilder result = new StringBuilder();
        text.codePoints().forEach(code -> {
            if (MARKDOWN_RESERVED.indexOf(code) >= 0) {
                result.append('\\');
            }
            result.appendCodePoint(code);
        });
        return result.toString();
    }

    /** 返回可安全插入 Telegram HTML 正文的文本。 */
    public static String escapeHtml(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
                .replace("\"", "&quot;").replace("'", "&#39;");
    }

    /** 给出 409 冲突的可公开原因，并引导操作者重新核对目标。 */
    public static String conflict(ConflictException conflict) {
        return "操作冲突（409）：" + Objects.requireNonNullElse(conflict.getMessage(), "状态已变更")
                + "。请刷新后核对最新状态再操作。";
    }
}
