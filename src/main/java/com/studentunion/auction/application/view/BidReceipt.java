package com.studentunion.auction.application.view;

import java.time.Instant;
import java.util.UUID;

/** 成功竞价的回执，其中增量为本次所冻，总额为该会员在本场尚未结算的全部冻结。 */
public record BidReceipt(UUID bidId, long bidAmount, long incrementalFreezeAmount, long totalFrozenForSession,
        int triggeredExtensionSeconds, Instant effectiveEndsAt, Instant placedAt) {}
