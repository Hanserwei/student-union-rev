package com.studentunion.telegrambot.client;

import java.time.Instant;
import java.util.Objects;

import org.jspecify.annotations.Nullable;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/**
 * 消息路由、回复和发言统计需要的最小字段。
 * @param messageId 本聊天内的消息编号
 * @param chat 所属聊天，决定能否进入管理入口
 * @param from 发送者，频道等无个人身份的消息可为空
 * @param date Telegram 发送时间，单位为 Unix 秒，不可访问的回调原消息为零
 * @param text 文本正文，非文本消息可为空
 */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record TelegramMessage(long messageId, TelegramChat chat, @Nullable TelegramUser from, long date,
        @Nullable String text) {
    /** @throws NullPointerException 消息缺少路由所需的聊天 */
    public TelegramMessage {
        Objects.requireNonNull(chat, "缺少消息所属的聊天");
    }

    /** 框架或诊断工具输出消息对象时也不应带出群聊正文和私聊输入。 */
    @Override
    public String toString() {
        return "TelegramMessage[messageId=" + messageId + "]";
    }

    /** 返回 Telegram 原始发送时刻。群统计独立使用采集时刻，避免重投改写已结算日。 */
    public Instant sentAt() {
        return Instant.ofEpochSecond(date);
    }
}
