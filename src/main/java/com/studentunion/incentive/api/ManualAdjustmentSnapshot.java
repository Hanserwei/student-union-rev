package com.studentunion.incentive.api;

import java.util.UUID;

/**
 * 人工调账首次入账的结果，同键重试时不受后续余额变化影响。
 *
 * @param ledgerEntryId 首次成功入账的分录标识
 * @param userId 实际调整的站内会员标识
 * @param kind 已调整的账本，POINTS 表示可用积分，REPUTATION 表示信誉
 * @param direction 入账方向，CREDIT 为增加，DEBIT 为扣减
 * @param amount 实际变动的正整数点数，单位由账本决定
 * @param balanceBefore 原分录入账前的可用积分或信誉值
 * @param balanceAfter 原分录入账后的可用积分或信誉值
 */
public record ManualAdjustmentSnapshot(
        UUID ledgerEntryId,
        UUID userId,
        String kind,
        String direction,
        long amount,
        long balanceBefore,
        long balanceAfter) {}
