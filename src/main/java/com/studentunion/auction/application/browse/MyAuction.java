package com.studentunion.auction.application.browse;

import org.jspecify.annotations.Nullable;
import com.studentunion.auction.application.view.Qualification;

/** 仅属于当前会员的场内最高价、冻结余额及结算所得资格。 */
public record MyAuction(AuctionCard session, long myHighestBid, long myFrozenPoints, String settlementState,
        @Nullable Qualification qualification) {}
