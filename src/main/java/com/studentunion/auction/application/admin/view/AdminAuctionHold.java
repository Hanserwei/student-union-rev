package com.studentunion.auction.application.admin.view;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** 会员在该场次的最高承诺额及当前担保余额，已关闭的持仓保留结算时刻。 */
public record AdminAuctionHold(UUID userId, long highestBidAmount, long frozenPoints, String settlementState,
        @Nullable Instant settledAt) {}
