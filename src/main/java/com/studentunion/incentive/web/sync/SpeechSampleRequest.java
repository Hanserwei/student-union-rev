package com.studentunion.incentive.web.sync;

import java.time.Instant;
import java.time.LocalDate;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** UTC 日累计发言快照；相同采样时间重放不会覆盖已有统计。 */
record SpeechSampleRequest(@Positive long telegramUserId, @NotNull LocalDate statDate,
        @NotNull @PositiveOrZero Integer messageCount, @NotNull Instant sampledAt) {}
