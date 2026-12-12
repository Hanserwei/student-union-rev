package com.studentunion.telegrambot.client;

import java.nio.charset.StandardCharsets;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 内联按钮在一次性回调和页面跳转中二选一。
 * @param text 按钮显示文字
 * @param callbackData 回调数据，1 至 64 个 UTF-8 字节，链接按钮为空
 * @param url 管理台链接，回调按钮为空
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record InlineKeyboardButton(String text, @Nullable String callbackData, @Nullable String url) {
    /** @throws IllegalArgumentException 缺少有效文字、按钮动作不唯一或回调超长 */
    public InlineKeyboardButton {
        if (text.isBlank() || (callbackData == null) == (url == null)
                || (url != null && url.isBlank())
                || (callbackData != null && (callbackData.isBlank()
                        || callbackData.getBytes(StandardCharsets.UTF_8).length > 64))) {
            throw new IllegalArgumentException("Telegram 按钮动作或长度无效");
        }
    }
}
