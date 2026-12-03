package com.studentunion.auction.application.admin.view;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import com.studentunion.auction.domain.AuctionStatus;

/** 场次列表按创建时间倒序；最高价在第一次出价前为空。 */
public record AdminAuctionSummary(UUID auctionId, String title, AuctionStatus status, Instant startsAt,
        Instant scheduledEndsAt, Instant effectiveEndsAt, @Nullable Long highestBidAmount, int bidCount,
        long version, Instant createdAt) {}
