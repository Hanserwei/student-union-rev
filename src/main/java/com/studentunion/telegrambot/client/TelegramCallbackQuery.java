package com.studentunion.telegrambot.client;

import java.util.Objects;

import org.jspecify.annotations.Nullable;

/**
 * 操作者来自点击事件，不采用回调原消息的发送者。
 * @param id 用于向 Telegram 确认本次点击的查询标识
 * @param from 实际点击按钮的用户
 * @param message 原始聊天消息，内联模式下可为空
 * @param data 回调数据，非数据类按钮可为空，不作为业务参数直接执行
 */
public record TelegramCallbackQuery(String id, TelegramUser from, @Nullable TelegramMessage message,
        @Nullable String data) {
    /** @throws NullPointerException 缺少用于识别点击者或确认查询的必要字段 */
    public TelegramCallbackQuery {
        Objects.requireNonNull(id, "缺少回调查询标识");
        Objects.requireNonNull(from, "缺少点击者身份");
    }
}
