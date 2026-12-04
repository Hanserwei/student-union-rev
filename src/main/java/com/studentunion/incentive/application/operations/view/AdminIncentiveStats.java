package com.studentunion.incentive.application.operations.view;

import java.math.BigInteger;
import java.time.LocalDate;

import org.jspecify.annotations.Nullable;

/** 全站积分汇总保留任意精度；尚未结算过日榜时最近结算日为空。 */
public record AdminIncentiveStats(long totalAccounts, BigInteger totalAvailablePoints, BigInteger totalFrozenPoints,
        long activeActivities, long enabledTasks, long unsettledSpeechDays, @Nullable LocalDate latestSettledSpeechDate) {}
