package com.studentunion.incentive.web.sync;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import tools.jackson.databind.annotation.JsonDeserialize;

import com.studentunion.shared.web.json.ExactIntegerConverter;
import com.studentunion.shared.web.json.ExactLongConverter;

/**
 * UTC 日累计发言快照；相同采样时间重放不会覆盖已有统计。
 *
 * @param telegramUserId 同步方观测的 Telegram 用户正整数标识，用于匹配当前有效绑定
 * @param statDate 发言统计所属的 UTC 自然日
 * @param messageCount 来源按该 UTC 自然日累计观测到的发言条数，必须为非负整数
 * @param sampledAt 来源采集累计数的 UTC 时刻，须在统计日起点与服务端当前时刻之间，用于判定采样先后
 */
record SpeechSampleRequest(
        @Positive @JsonDeserialize(converter = ExactLongConverter.class) long telegramUserId,
        @NotNull LocalDate statDate,
        @NotNull @PositiveOrZero @JsonDeserialize(converter = ExactIntegerConverter.class) Integer messageCount,
        @NotNull Instant sampledAt) {}
