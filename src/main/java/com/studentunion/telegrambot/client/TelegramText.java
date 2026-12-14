package com.studentunion.telegrambot.client;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

/**
 * 发送和编辑共用的消息正文。选择格式时由处理器预先转义插值部分。
 * @param text 非空消息，包含标签和转义实体在内最多 4096 个 Unicode 码点
 * @param parseMode 格式名称，如 HTML 或 MarkdownV2，空值表示纯文本
 * @param replyMarkup 随附按钮，无键盘时为空
 */
public record TelegramText(String text, @Nullable String parseMode, @Nullable InlineKeyboardMarkup replyMarkup) {
    /** Telegram 单条消息的字符上限。 */
    public static final int LIMIT = 4096;

    /** @throws IllegalArgumentException 正文空白或超过单条发送上限 */
    public TelegramText {
        if (text.isBlank() || text.codePointCount(0, text.length()) > LIMIT) {
            throw new IllegalArgumentException("Telegram 消息须为 1 至 4096 个字符");
        }
    }

    /** 仅供调用方显式拆分页码，不自动拆分带键盘的卡片。纯文本按完整码点切分，跳过空页。 */
    public static List<String> pages(String text) {
        List<String> parts = new ArrayList<>();
        String rest = text;
        while (rest.codePointCount(0, rest.length()) > LIMIT) {
            int end = rest.offsetByCodePoints(0, LIMIT);
            int line = rest.lastIndexOf('\n', end - 1);
            int split = line > 0 ? line + 1 : end;
            String part = rest.substring(0, split);
            if (!part.isBlank()) {
                parts.add(part);
            }
            rest = rest.substring(split);
        }
        if (!rest.isBlank()) {
            parts.add(rest);
        }
        return List.copyOf(parts);
    }

    /** 回复可能包含审核摘要、操作原因和一次性令牌，日志仅允许识别载荷类型。 */
    @Override
    public String toString() {
        return "TelegramText[redacted]";
    }
}
