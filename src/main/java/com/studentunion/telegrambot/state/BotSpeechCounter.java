package com.studentunion.telegrambot.state;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 一次稳定的待同步快照，业务榜单接收全日累计数。
 * @param statDate UTC 统计日
 * @param telegramUserId 发言者的 Telegram 标识
 * @param messageCount 读到的累计条数，含先前已同步部分
 * @param lastMessageAt 该日最新发言的原始时间，乱序到达时不回退
 * @param syncedCount 上一次成功确认的累计条数，首次同步前为零
 */
public record BotSpeechCounter(LocalDate statDate, long telegramUserId, int messageCount, Instant lastMessageAt,
        int syncedCount) {
}
