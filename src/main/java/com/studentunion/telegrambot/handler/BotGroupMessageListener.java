package com.studentunion.telegrambot.handler;

import com.studentunion.telegrambot.client.TelegramMessage;

/** 独立注册的群消息观察者，不具备私聊操作员权限。 */
@FunctionalInterface
public interface BotGroupMessageListener {
    /** 处理普通群或超级群的消息。监听器须自行限定来源群并考虑 Telegram 重投。 */
    void onGroupMessage(TelegramMessage message);
}
