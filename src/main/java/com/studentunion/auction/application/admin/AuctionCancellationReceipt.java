package com.studentunion.auction.application.admin;

import java.util.UUID;
import com.studentunion.auction.domain.AuctionStatus;

/** 退款人数与总额按本次实际关闭的持仓统计。 */
public record AuctionCancellationReceipt(UUID auctionId, AuctionStatus status, long version, int refundedCount,
        long refundedPointsTotal) {}
