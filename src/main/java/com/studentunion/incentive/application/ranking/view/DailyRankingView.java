package com.studentunion.incentive.application.ranking.view;

import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

/** 本人的单日榜单，未上榜时名次为空。奖励为实际结算到账的积分。 */
public record DailyRankingView(LocalDate statDate, @Nullable Integer rankPosition, int messageCount,
        long rewardPoints, String settlementStatus) {}
