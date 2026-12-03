package com.studentunion.auction.application.browse;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import com.studentunion.auction.domain.AuctionStatus;

/** 场次公开摘要；biddable 表示当前时间允许受理出价，个人资格另行校验。 */
public record AuctionCard(UUID id, String title, @Nullable String coverUrl, long startingPrice, long minBidIncrement,
        @Nullable Long highestBidAmount, int bidCount, Instant startsAt, Instant effectiveEndsAt,
        AuctionStatus status, boolean biddable) {}
