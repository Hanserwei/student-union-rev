package com.studentunion.telegrambot.client;

import org.jspecify.annotations.Nullable;

/**
 * 发送和编辑共用的消息正文。选择格式时由处理器预先转义插值部分。
 * @param text 非空消息，实体解析后最多 4096 个字符
 * @param parseMode 格式名称，如 HTML 或 MarkdownV2，空值表示纯文本
 * @param replyMarkup 随附按钮，无键盘时为空
 */
public record TelegramText(String text, @Nullable String parseMode, @Nullable InlineKeyboardMarkup replyMarkup) {
    /** @throws IllegalArgumentException 正文为空白 */
    public TelegramText {
        if (text.isBlank()) {
            throw new IllegalArgumentException("Telegram 消息不能为空");
        }
    }

    /** 回复可能包含审核摘要、操作原因和一次性令牌，日志仅允许识别载荷类型。 */
    @Override
    public String toString() {
        return "TelegramText[redacted]";
    }
}
