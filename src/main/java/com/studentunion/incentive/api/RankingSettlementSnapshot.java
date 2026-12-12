package com.studentunion.incentive.api;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 人工补结回执，同一统计日只发放一次奖励。
 *
 * @param statDate 已结算的 UTC 统计日
 * @param alreadySettled 本次调用前是否已完成日结，为真时沿用原回执
 * @param settledAt 首次完成日结的 UTC 时刻
 * @param settledCount 已冻结成绩的参榜人数，空榜为零
 */
public record RankingSettlementSnapshot(
        LocalDate statDate,
        boolean alreadySettled,
        Instant settledAt,
        int settledCount) {}
