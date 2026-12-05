package com.studentunion.auction.application.admin;

import java.util.UUID;
import com.studentunion.auction.domain.AuctionStatus;

/**
 * 退款人数与总额按本次实际关闭的持仓统计。
 *
 * @param auctionId 出价、持仓和资格发放共同归属的拍卖场次标识
 * @param status 完成本次取消后的场次状态 CANCELLED
 * @param version 场次的持久化版本，后续管理写请求须原样回传
 * @param refundedCount 本次取消时实际退回冻结积分的会员人数，空场为零
 * @param refundedPointsTotal 本次退回给全体参与者的整数积分合计，范围为零至 Long.MAX_VALUE
 */
public record AuctionCancellationReceipt(
        UUID auctionId,
        AuctionStatus status,
        long version,
        int refundedCount,
        long refundedPointsTotal) {}
