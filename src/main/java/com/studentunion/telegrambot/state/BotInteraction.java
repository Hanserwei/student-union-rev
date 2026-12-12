package com.studentunion.telegrambot.state;

import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.client.TelegramUpdate;

/** 对同一用户串行处理私聊步骤，重复更新不会再次执行写操作。 */
@FunctionalInterface
public interface BotInteraction {
    /** 先原子提交更新与业务，再发送回复。返回空表示处理器已安排回复。 */
    @Nullable
    String handle(TelegramOperator operator, TelegramUpdate update, Supplier<@Nullable String> action);
}
