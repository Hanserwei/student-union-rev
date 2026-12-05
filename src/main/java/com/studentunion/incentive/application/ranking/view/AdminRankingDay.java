package com.studentunion.incentive.application.ranking.view;

import java.time.Instant;
import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

import com.studentunion.incentive.infrastructure.ranking.SpeechRank;
import com.studentunion.shared.domain.PageResult;

/**
 * 后台日榜快照。未结算时展示当前有效名次和零已发积分，人数覆盖全部分页。
 *
 * @param statDate 发言统计所属的 UTC 自然日
 * @param settled 当日是否已写入日结标记，空榜也可结算
 * @param settledAt 当日首次成功结算的 UTC 时刻，仍为实时榜时为空
 * @param participantCount 当日合格参榜会员人数，结算后取已冻结成绩的数量
 * @param rankings 按当日名次从前到后排列的分页成绩，已结算时使用发奖快照
 */
public record AdminRankingDay(
        LocalDate statDate,
        boolean settled,
        @Nullable Instant settledAt,
        int participantCount,
        PageResult<SpeechRank> rankings) {}
