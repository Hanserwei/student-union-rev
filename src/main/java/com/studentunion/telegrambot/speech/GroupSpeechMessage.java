package com.studentunion.telegrambot.speech;

import java.time.Instant;

/**
 * 仅保留一次计数所需的来源信息。
 * @param chatId 允许采集的群号
 * @param messageId 在该群内稳定的消息编号
 * @param senderId 发送者的 Telegram 编号
 * @param receivedAt 本次采集的 UTC 时刻
 */
public record GroupSpeechMessage(long chatId, long messageId, long senderId, Instant receivedAt) {}
