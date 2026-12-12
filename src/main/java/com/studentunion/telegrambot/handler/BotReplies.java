package com.studentunion.telegrambot.handler;

import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.state.BotCommitActions;

/** 私聊处理器的纯发送出口，只在业务提交后执行 Telegram 请求。 */
public final class BotReplies {
    private BotReplies() {}

    /** 保留纯文本发送语义。 */
    public static void send(TelegramApiClient api, long chatId, String text) {
        BotCommitActions.deliver(() -> TelegramText.pages(text).forEach(page -> api.sendMessage(chatId, page)));
    }

    /** 键盘关联的回调记录必须先于卡片提交。 */
    public static void send(TelegramApiClient api, long chatId, TelegramText text) {
        BotCommitActions.deliver(() -> api.sendMessage(chatId, text));
    }

    /** 原消息在事务失败时继续保留，允许重试。 */
    public static void edit(TelegramApiClient api, TelegramMessage message, TelegramText text) {
        BotCommitActions.deliver(() -> api.editMessageText(message, text));
    }
}
