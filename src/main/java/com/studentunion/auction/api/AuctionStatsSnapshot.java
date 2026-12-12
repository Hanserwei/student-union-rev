package com.studentunion.auction.api;

import java.math.BigInteger;

/**
 * 竞拍工作台按实际截止时刻区分尚未截止和待交割的场次。
 *
 * @param scheduledCount 尚待上架的场次数
 * @param activeOpenCount 已上架且尚未截止的场次数，包含尚未开拍的场次
 * @param duePendingSettlementCount 已截止但仍待交割的场次数
 * @param settledCount 已完成交割的场次数，包含已结算的空场
 * @param cancelledCount 已取消的场次数
 * @param totalHeldPoints 全站尚未释放的整数积分之和，保留跨持仓汇总的完整精度
 */
public record AuctionStatsSnapshot(
        long scheduledCount,
        long activeOpenCount,
        long duePendingSettlementCount,
        long settledCount,
        long cancelledCount,
        BigInteger totalHeldPoints) {}
