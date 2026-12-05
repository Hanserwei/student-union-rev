package com.studentunion.incentive.application.ranking.view;

import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

/**
 * 本人的单日榜单，未上榜时名次为空。奖励为实际结算到账的积分。
 *
 * @param statDate 发言统计所属的 UTC 自然日
 * @param rankPosition 当日从一开始的个人名次，无参榜名次或历史日尚未结算时为空
 * @param messageCount 会员在该 UTC 自然日内累计的非负发言条数
 * @param rewardPoints 该日结算已实际发给本人的整数积分，缺席或尚未结算时为零
 * @param settlementStatus 该 UTC 日是否已关闭，SETTLED 为已结算，UNSETTLED 为尚未结算
 */
public record DailyRankingView(
        LocalDate statDate,
        @Nullable Integer rankPosition,
        int messageCount,
        long rewardPoints,
        String settlementStatus) {}
