package com.studentunion.auction.application.view;

import java.time.Instant;

/** 榜单中一次有效出价及其公开参与者资料。 */
public record BidEntry(PublicBidder bidder, long bidAmount, Instant placedAt) {}
