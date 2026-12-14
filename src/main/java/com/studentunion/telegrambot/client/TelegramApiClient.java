package com.studentunion.telegrambot.client;

import java.util.List;

import org.jspecify.annotations.Nullable;

/** 模块内 Bot API 端口。调用失败只传播脱敏后的异常，调用者不得记录令牌或完整更新。 */
public interface TelegramApiClient {
    /** 共享限流窗口内暂停领取通知。真正出站前仍会再检查一次，以覆盖并发更新窗口的情况。 */
    boolean coolingDown();

    /**
     * 发送无格式的中文回复，返回可用于后续编辑的消息。
     * @throws TelegramApiException 发送失败
     */
    default TelegramMessage sendMessage(long chatId, String text) {
        return sendMessage(chatId, new TelegramText(text, null, null));
    }

    /**
     * 向指定聊天发送正文和可选键盘，返回 Telegram 确认的消息。
     * @throws TelegramApiException 发送失败
     */
    TelegramMessage sendMessage(long chatId, TelegramText content);

    /**
     * 在原聊天中编辑已发送的普通消息并返回更新后的内容。
     * @throws TelegramApiException 消息不可编辑或请求失败
     */
    TelegramMessage editMessageText(TelegramMessage original, TelegramText content);

    /**
     * 发送运营头图，返回可编辑的照片消息。
     * @throws TelegramApiException 上传或发送失败
     */
    TelegramMessage sendPhoto(long chatId, TelegramPhoto content);

    /**
     * 原地替换照片、配文与键盘，内容相同时返回原消息。
     * @throws TelegramApiException 消息不可编辑或上传失败
     */
    TelegramMessage editMessageMedia(TelegramMessage original, TelegramPhoto content);

    /**
     * 保留照片，仅更新配文与键盘，内容相同时返回原消息。
     * @throws TelegramApiException 消息不可编辑或请求失败
     */
    TelegramMessage editMessageCaption(TelegramMessage original, TelegramText content);

    /**
     * 结束按钮等待状态。提示为空时仅确认点击。
     * @throws TelegramApiException 查询已过期或请求失败
     */
    void answerCallbackQuery(TelegramCallbackQuery query, @Nullable String notice);

    /**
     * 拉取从 offset 开始的一批更新，零表示从尚未确认的最早更新开始。
     * @throws TelegramApiException 拉取失败或返回格式无效
     */
    List<TelegramUpdate> getUpdates(long offset);
}
