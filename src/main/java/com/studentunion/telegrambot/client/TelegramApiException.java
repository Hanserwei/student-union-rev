package com.studentunion.telegrambot.client;

/** 传输异常的公开边界。原始 URL 含 Bot 令牌，响应体也可能包含私人数据，均不保留。 */
public final class TelegramApiException extends RuntimeException {
    TelegramApiException(String method) {
        super("Telegram " + method + " 请求失败");
    }
}
