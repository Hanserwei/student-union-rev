package com.studentunion.telegrambot.testsupport;

import java.util.List;
import java.util.Objects;

import org.jspecify.annotations.Nullable;

import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramPhoto;
import com.studentunion.telegrambot.client.TelegramText;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.notNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 记录单个私聊的出站卡片与非空回调应答，保留图文编辑方式供下一次点击使用。 */
public final class BotReplyRecorder {
    private final TelegramApiClient api;
    private final TelegramChat chat;
    private @Nullable TelegramText response;
    private boolean photo;
    private String method = "";

    /** 只有发往本私聊的消息才可作为下一轮断言的依据。 */
    public BotReplyRecorder(long chatId) {
        this(chatId, mock(CALLS_REAL_METHODS));
    }

    /** 持久化测试可传入 Spring 容器内的同一出站替身，保留真实分发器和事务代理。 */
    public BotReplyRecorder(long chatId, TelegramApiClient api) {
        this.api = api;
        chat = new TelegramChat(chatId, "private");
        when(api.sendMessage(eq(chatId), any(TelegramText.class)))
                .thenAnswer(call -> capture("sendMessage", call.getArgument(1), false));
        when(api.editMessageText(any(), any()))
                .thenAnswer(call -> capture("editMessageText", call.getArgument(1), false));
        when(api.editMessageCaption(any(), any()))
                .thenAnswer(call -> capture("editMessageCaption", call.getArgument(1), true));
        when(api.sendPhoto(eq(chatId), any())).thenAnswer(call -> image("sendPhoto", call.getArgument(1)));
        when(api.editMessageMedia(any(), any())).thenAnswer(call -> image("editMessageMedia", call.getArgument(1)));
        doAnswer(call -> {
            response = new TelegramText(call.getArgument(1), null, null);
            return null;
        }).when(api).answerCallbackQuery(any(), notNull());
    }

    /** 清空本轮回复，保留原卡片的图文类型。 */
    public void reset() {
        response = null;
    }

    /** 返回可注入发送故障和验证调用次数的网络替身。 */
    public TelegramApiClient api() { return api; }

    /** 没有收到本轮消息时立即失败，避免沿用前一张卡片。 */
    public TelegramText last() { return Objects.requireNonNull(response, "本轮没有收到私聊回复"); }

    /** 保留键盘中原有的行内和行间顺序。 */
    public List<InlineKeyboardButton> buttons() {
        TelegramText reply = last();
        return reply.replyMarkup() == null
                ? List.of()
                : reply.replyMarkup().inlineKeyboard().stream().flatMap(List::stream).toList();
    }

    /** 返回最后一次出站卡片使用的 API 方法。 */
    public String method() { return method; }

    /** 原消息是否含有可编辑的照片。 */
    public boolean photo() { return photo; }

    private TelegramMessage image(String operation, TelegramPhoto content) {
        return capture(operation, new TelegramText(content.caption(), content.parseMode(), content.replyMarkup()),
                true);
    }

    private TelegramMessage capture(String operation, TelegramText content, boolean hasPhoto) {
        method = operation;
        photo = hasPhoto;
        response = content;
        return new TelegramMessage(21, chat, null, 100, content.text());
    }
}
