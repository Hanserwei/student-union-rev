package com.studentunion.telegrambot.client;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * Telegram 外部发送者，只允许按数字标识查找绑定。
 * @param id Telegram 用户标识，使用 long 保留大整数精度
 * @param isBot 是否为机器人账号
 * @param username 可变的外部用户名，未设置时为空
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TelegramUser(long id, boolean isBot, @Nullable String username) {
}
