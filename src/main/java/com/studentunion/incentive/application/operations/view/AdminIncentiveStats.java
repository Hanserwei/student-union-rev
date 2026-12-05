package com.studentunion.incentive.application.operations.view;

import java.math.BigInteger;
import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

/**
 * 全站积分汇总保留任意精度；尚未结算过日榜时最近结算日为空。
 *
 * @param totalAccounts 已建立激励账户的会员数，无余额变动且未开户的会员不计入
 * @param totalAvailablePoints 全部激励账户可支配整数积分之和，以任意精度汇总
 * @param totalFrozenPoints 全部激励账户已冻结整数积分之和，以任意精度汇总
 * @param activeActivities 已发布且当前 UTC 时刻位于生效窗口内的活动数
 * @param enabledTasks 当前向会员开放的任务定义数
 * @param unsettledSpeechDays 已结束且有发言采样、尚无结算标记的 UTC 自然日数
 * @param latestSettledSpeechDate 最近一次已结算的发言统计日（UTC），尚无日结时为空
 */
public record AdminIncentiveStats(
        long totalAccounts,
        BigInteger totalAvailablePoints,
        BigInteger totalFrozenPoints,
        long activeActivities,
        long enabledTasks,
        long unsettledSpeechDays,
        @Nullable LocalDate latestSettledSpeechDate) {}
