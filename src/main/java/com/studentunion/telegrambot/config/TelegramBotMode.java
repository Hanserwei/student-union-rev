package com.studentunion.telegrambot.config;

/** 同一 Bot 同时只启用一种更新接收方式。 */
public enum TelegramBotMode {
    /** Telegram 主动推送到带密钥校验的入口。 */
    WEBHOOK,
    /** 单实例主动拉取并在分发后保存游标。 */
    POLLING
}
