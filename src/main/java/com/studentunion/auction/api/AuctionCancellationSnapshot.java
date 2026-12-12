package com.studentunion.auction.api;

import java.util.UUID;

/**
 * 场次取消回执，退款以本次实际关闭的持仓为准。
 *
 * @param auctionId 已取消的场次标识
 * @param status 取消后的场次状态 CANCELLED
 * @param version 本次保存后的场次版本
 * @param refundedCount 实际退回担保的会员人数，空场为零
 * @param refundedPointsTotal 退回的整数积分合计，空场为零
 */
public record AuctionCancellationSnapshot(
        UUID auctionId,
        String status,
        long version,
        int refundedCount,
        long refundedPointsTotal) {}
