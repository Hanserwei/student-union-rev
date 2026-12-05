package com.studentunion.incentive.application.ranking.view;

import org.jspecify.annotations.Nullable;

/**
 * 从前一档之后至所列名次（含）的奖励积分；无上界时覆盖所有剩余名次。
 *
 * @param throughRank 本档适用的最大名次，包含该名次，空值表示末档无上界
 * @param rewardPoints 进入本档的每名会员可获的非负整数积分
 */
public record RankingRewardTier(@Nullable Integer throughRank, long rewardPoints) {}
