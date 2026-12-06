package com.studentunion.incentive.application.ranking.view;

import java.time.LocalDate;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 工作台专用的日榜成绩，包含用于核对账目的真实用户名。
 * @param statDate 统计所属 UTC 自然日
 * @param userId 参榜会员的稳定标识
 * @param rankPosition 当日全榜名次，关键词筛选后仍保留
 * @param messageCount 会员的当日发言量
 * @param rewardPoints 已结算的实际奖励，实时榜为零
 * @param username 会员账号名，历史成绩无法关联到身份记录时为空
 */
public record AdminRankingEntry(LocalDate statDate, UUID userId, int rankPosition, int messageCount,
        long rewardPoints, @Nullable String username) {}
