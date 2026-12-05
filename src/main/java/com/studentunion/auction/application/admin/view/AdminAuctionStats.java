package com.studentunion.auction.application.admin.view;

import java.math.BigInteger;

/**
 * 已上架场次按实际截止时刻拆分为开放与待交割，冻结总积分保留跨持仓求和的完整精度。
 *
 * @param scheduledCount 尚待上架的 SCHEDULED 场次数
 * @param activeOpenCount 已上架且尚未到实际截止时刻的场次数，包含待开拍场次
 * @param duePendingSettlementCount 已到实际截止时刻且仍为 ACTIVE 的待交割场次数
 * @param settledCount 已完成到期交割的场次数，包含到期空场
 * @param cancelledCount 管理员已取消的场次数
 * @param totalHeldPoints 全站所有 HELD 持仓尚冻结的整数积分之和，保留完整精度
 */
public record AdminAuctionStats(
        long scheduledCount,
        long activeOpenCount,
        long duePendingSettlementCount,
        long settledCount,
        long cancelledCount,
        BigInteger totalHeldPoints) {}
