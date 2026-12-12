package com.studentunion.incentive.api;

import java.math.BigInteger;
import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

/**
 * 全站激励工作台快照，跨账户汇总的积分保留完整精度。
 *
 * @param totalAccounts 已建立激励账户的会员数
 * @param totalAvailablePoints 全部账户当前可用的整数积分合计
 * @param totalFrozenPoints 全部账户仍被冻结的整数积分合计
 * @param activeActivities 已发布且正处于生效窗口内的活动数
 * @param enabledTasks 当前启用的任务数
 * @param unsettledSpeechDays 已结束且有采样、尚未结算的 UTC 自然日数
 * @param latestSettledSpeechDate 最近已结算的 UTC 统计日，从未结算时为空
 */
public record IncentiveStatsSnapshot(
        long totalAccounts,
        BigInteger totalAvailablePoints,
        BigInteger totalFrozenPoints,
        long activeActivities,
        long enabledTasks,
        long unsettledSpeechDays,
        @Nullable LocalDate latestSettledSpeechDate) {}
