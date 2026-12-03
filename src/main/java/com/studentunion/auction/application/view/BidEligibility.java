package com.studentunion.auction.application.view;

import org.jspecify.annotations.Nullable;

/** 当前登录会员在本场、当前时刻的参拍资格；资金和价格以事务内再次核验为准。 */
public record BidEligibility(boolean telegramBound, long reputationScore, long availablePoints, long myFrozenPoints,
        @Nullable Long myHighestBid, @Nullable Long minNextBidAmount, boolean canBid, @Nullable String ineligibleReason) {}
