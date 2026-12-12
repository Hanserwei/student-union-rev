package com.studentunion.telegrambot.handler;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.state.BotConversation;

/**
 * 活跃对话的本轮输入，除取消命令外优先于普通私聊命令。
 * @param operator 经过本次身份核验的操作员
 * @param message 本轮输入，非文本消息的正文可为空
 * @param conversation 属于该操作员且未过期的步骤及业务快照
 */
public record BotConversationContext(TelegramOperator operator, TelegramMessage message, BotConversation conversation) {
}
