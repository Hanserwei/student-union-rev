package com.studentunion.auction.application.admin.view;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/**
 * 会员在该场次的最高承诺额及当前担保余额，已关闭的持仓保留结算时刻。
 *
 * @param userId 本场持有该笔冻结担保的会员标识
 * @param highestBidAmount 该会员在本场已被接受的最高整数积分报价，退款后仍保留
 * @param frozenPoints 该会员在本场仍被冻结的整数积分，持仓交割或退款后为零
 * @param settlementState 个人担保的处理结果，HELD 表示冻结中，SETTLED_WINNER 表示中标核销，REFUNDED 表示已退回
 * @param settledAt 该持仓完成中标核销或退款的 UTC 时刻，冻结期间为空
 */
public record AdminAuctionHold(
        UUID userId,
        long highestBidAmount,
        long frozenPoints,
        String settlementState,
        @Nullable Instant settledAt) {}
