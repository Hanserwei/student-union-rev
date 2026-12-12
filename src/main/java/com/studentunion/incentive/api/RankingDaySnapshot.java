package com.studentunion.incentive.api;

import java.time.Instant;
import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.PageResult;

/**
 * 同一统计日的实时榜或已结算成绩，筛选只影响分页结果。
 *
 * @param statDate 发言归属的 UTC 自然日
 * @param settled 是否已有日结标记，空榜也可结算
 * @param settledAt 首次完成日结的 UTC 时刻，实时榜为空
 * @param participantCount 当日符合资格的全榜人数，不受关键词和分页影响
 * @param rankings 按全榜名次升序排列的成绩页，总记录数为筛选匹配人数
 */
public record RankingDaySnapshot(
        LocalDate statDate,
        boolean settled,
        @Nullable Instant settledAt,
        int participantCount,
        PageResult<RankingEntrySnapshot> rankings) {}
