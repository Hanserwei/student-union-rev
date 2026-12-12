package com.studentunion.telegrambot.handler;

import java.util.Objects;

import com.studentunion.shared.error.ConflictException;

/** 处理器共用的纯文本长度约束和安全插值。转义仅用于消息正文，不能代替 URL 校验。 */
public final class BotTextFormatter {
    private static final String MARKDOWN_RESERVED = "\\_*[]()~`>#+-=|{}.!";

    private BotTextFormatter() {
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
