package com.studentunion.auction.application.view;

import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import com.studentunion.auction.application.browse.AuctionCard;
import com.studentunion.auction.domain.AuctionRules;

/** 本场详情、延时预算、出价榜和会员专属资格快照。 */
public record AuctionDetail(AuctionCard session, String itemDescription, String rulesText, String noticeText,
        AuctionRules rules, Instant scheduledEndsAt, int totalExtendedSeconds, int remainingExtensionSeconds,
        List<BidEntry> bids, @Nullable AuctionWinner winner, BidEligibility eligibility) {}
