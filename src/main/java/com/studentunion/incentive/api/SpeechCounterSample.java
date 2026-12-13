package com.studentunion.incentive.api;

import java.time.Instant;

/**
 * 结算时重新读取的单一 Telegram 来源的全日累计快照，会员归属由激励模块通过身份端口核验。
 * @param telegramUserId 发言来源的 Telegram 用户标识
 * @param messageCount 截至日结的非负累计条数
 * @param sampledAt 当日最后一次收到发言的 UTC 时间，用于与人工采样比较
 */
public record SpeechCounterSample(long telegramUserId, int messageCount, Instant sampledAt) {}
