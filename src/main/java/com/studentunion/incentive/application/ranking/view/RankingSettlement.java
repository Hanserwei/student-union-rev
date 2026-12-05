package com.studentunion.incentive.application.ranking.view;

import java.time.Instant;
import java.time.LocalDate;

/**
 * 手动日结回执，重复请求沿用首次的时间和实际结算人数。
 *
 * @param statDate 发言统计所属的 UTC 自然日
 * @param alreadySettled 本次调用前该日是否已完成结算，重放时返回首次结算结果
 * @param settledAt 当日首次完成结算的 UTC 时刻，补结重试时沿用
 * @param settledCount 当日已冻结结算成绩的参榜人数，空榜结算为零
 */
public record RankingSettlement(
        LocalDate statDate,
        boolean alreadySettled,
        Instant settledAt,
        int settledCount) {}
