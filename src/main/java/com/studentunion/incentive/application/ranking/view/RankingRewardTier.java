package com.studentunion.incentive.application.ranking.view;

import org.jspecify.annotations.Nullable;

/** 从前一档之后至所列名次（含）的奖励积分；无上界时覆盖所有剩余名次。 */
public record RankingRewardTier(@Nullable Integer throughRank, long rewardPoints) {}
