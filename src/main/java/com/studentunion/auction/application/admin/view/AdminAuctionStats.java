package com.studentunion.auction.application.admin.view;

import java.math.BigInteger;

/** 已上架场次按实际截止时刻拆分为开放与待交割，冻结总积分保留跨持仓求和的完整精度。 */
public record AdminAuctionStats(long scheduledCount, long activeOpenCount, long duePendingSettlementCount,
        long settledCount, long cancelledCount, BigInteger totalHeldPoints) {}
