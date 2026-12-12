package com.studentunion.telegrambot.handler;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.client.TelegramCallbackQuery;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.state.BotCallbackAction;

/**
 * 一次性按钮已通过操作者和过期检查，处理器只信任服务端保存的参数。
 * @param operator 实际点击者对应的站内操作员
 * @param query 原始点击事件，确认由分发器负责
 * @param message 已核验为本人私聊的原消息，可用于编辑按钮
 * @param action 服务端保存的动作、业务载荷、版本及幂等键
 */
public record BotCallbackContext(TelegramOperator operator, TelegramCallbackQuery query,
        TelegramMessage message, BotCallbackAction action) {
}
