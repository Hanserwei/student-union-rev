package com.studentunion.auction.application.admin.view;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** 出价记录始终保留出价人标识；公开资料已不可见时，昵称与头像为空。 */
public record AdminAuctionBid(UUID bidId, UUID userId, @Nullable String displayName, @Nullable String avatarUrl,
        long bidAmount, long incrementalFreezeAmount, int triggeredExtensionSeconds, Instant placedAt) {}
