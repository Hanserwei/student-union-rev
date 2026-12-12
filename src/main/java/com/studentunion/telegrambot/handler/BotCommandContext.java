package com.studentunion.telegrambot.handler;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.client.TelegramMessage;

/**
 * 已通过实时身份查询的私聊命令。
 * @param operator 当前站内操作者，不能跨更新复用
 * @param message 原始私聊消息，可用于定位回复
 * @param command 小写命令名，不含斜线和 Bot 后缀
 * @param arguments 去除首尾空白的参数原文，无参数时为空串
 */
public record BotCommandContext(TelegramOperator operator, TelegramMessage message, String command, String arguments) {
}
