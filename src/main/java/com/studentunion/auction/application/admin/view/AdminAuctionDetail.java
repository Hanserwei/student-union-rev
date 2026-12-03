package com.studentunion.auction.application.admin.view;

import java.math.BigInteger;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionStatus;

/** 场次运营快照。取消后保留历史领先者，实际中标人由资格发放记录确定。 */
public record AdminAuctionDetail(UUID auctionId, String title, String itemDescription, String rulesText,
        String noticeText, @Nullable String coverUrl, AuctionRules rules, AuctionStatus status, Instant startsAt,
        Instant scheduledEndsAt, Instant effectiveEndsAt, int totalExtendedSeconds, @Nullable Long highestBidAmount,
        @Nullable UUID highestBidderUserId, int bidCount, @Nullable Instant settledAt, long version, Instant createdAt,
        Instant modifiedAt, long heldCount, BigInteger heldPointsTotal, long refundedCount, @Nullable UUID winnerUserId,
        @Nullable AuctionQualificationEntry qualification) {}
