package com.studentunion.telegrambot.client;

import java.time.Duration;

/** 传输异常的公开边界。原始 URL 含 Bot 令牌，响应体也可能包含私人数据，均不保留。 */
public final class TelegramApiException extends RuntimeException {
    private final int statusCode;
    private final Duration retryAfter;
    private final boolean localCooldown;

    TelegramApiException(String method) {
        this(method, 0, Duration.ZERO);
    }

    TelegramApiException(String method, int statusCode, Duration retryAfter) {
        this(method, statusCode, retryAfter, false);
    }

    private TelegramApiException(String method, int statusCode, Duration retryAfter, boolean localCooldown) {
        super(localCooldown
                ? "Telegram " + method + " 处于本地限流窗口"
                : "Telegram " + method + " 请求失败" + (statusCode > 0 ? "，上游状态码 " + statusCode : ""));
        this.statusCode = statusCode;
        this.retryAfter = retryAfter;
        this.localCooldown = localCooldown;
    }

    static TelegramApiException deferred(String method, Duration remaining) {
        return new TelegramApiException(method, 429, remaining, true);
    }

    /** 仅本地窗口拦下、尚未发起 HTTP 的请求返回真，远端 429 仍计一次尝试。 */
    public boolean localCooldown() {
        return localCooldown;
    }

    /** 本地冷却沿用 429，其余保留 HTTP 或 Telegram 数值错误码，零表示远端执行结果未知。 */
    public int statusCode() {
        return statusCode;
    }

    /** 远端要求的最短等待时间或本地剩余冷却时间，未指定时为零。 */
    public Duration retryAfter() {
        return retryAfter;
    }
}
