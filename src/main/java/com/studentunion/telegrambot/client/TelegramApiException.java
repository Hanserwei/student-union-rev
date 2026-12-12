package com.studentunion.telegrambot.client;

import java.time.Duration;

/** 传输异常的公开边界。原始 URL 含 Bot 令牌，响应体也可能包含私人数据，均不保留。 */
public final class TelegramApiException extends RuntimeException {
    private final int statusCode;
    private final Duration retryAfter;

    TelegramApiException(String method) {
        this(method, 0, Duration.ZERO);
    }

    TelegramApiException(String method, int statusCode, Duration retryAfter) {
        super("Telegram " + method + " 请求失败" + (statusCode > 0 ? "，上游状态码 " + statusCode : ""));
        this.statusCode = statusCode;
        this.retryAfter = retryAfter;
    }

    /** 仅保留 HTTP 或 Telegram 数值错误码，零表示远端执行结果未知。 */
    public int statusCode() {
        return statusCode;
    }

    /** 远端要求的最短等待时间，未指定时为零。 */
    public Duration retryAfter() {
        return retryAfter;
    }
}
