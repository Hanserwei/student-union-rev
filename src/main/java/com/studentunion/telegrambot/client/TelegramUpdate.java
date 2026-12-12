package com.studentunion.telegrambot.client;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 两种接收模式共用的更新投影。未知更新仅确认游标，不触发管理操作。
 * @param updateId Telegram 分配的更新序号
 * @param message 新消息，其他更新类型为空
 * @param callbackQuery 内联按钮点击，其他更新类型为空
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TelegramUpdate(long updateId, @Nullable TelegramMessage message,
        @Nullable TelegramCallbackQuery callbackQuery) {
    /** @throws IllegalArgumentException 更新序号为负或消息与按钮点击同时出现 */
    public TelegramUpdate {
        if (updateId < 0 || (message != null && callbackQuery != null)) {
            throw new IllegalArgumentException("Telegram 更新序号或类型无效");
        }
    }
}
