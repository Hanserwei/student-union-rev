package com.studentunion.incentive.api;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 供管理员核对发奖结果的单条日榜成绩，含站内账号信息，仅限运营场景。
 *
 * @param userId 参榜会员的站内标识
 * @param username 会员用户名，历史成绩无法关联账号时为空
 * @param rankPosition 当日全榜名次，从一开始
 * @param messageCount 统计日内累计发言条数
 * @param rewardPoints 已结算的实际奖励积分，实时榜为零
 */
public record RankingEntrySnapshot(
        UUID userId,
        @Nullable String username,
        int rankPosition,
        int messageCount,
        long rewardPoints) {}
