package com.studentunion.auction.application.view;

import org.jspecify.annotations.Nullable;

/**
 * 当前登录会员在本场、当前时刻的参拍资格；资金和价格以事务内再次核验为准。
 *
 * @param telegramBound 本人是否有有效 Telegram 绑定，出价要求已绑定
 * @param reputationScore 本人当前的非负整数信誉值，出价要求大于零
 * @param availablePoints 本人当前可用于追加担保的非负整数积分
 * @param myFrozenPoints 当前会员在本场尚未释放的担保积分，未参拍或已释放时为零
 * @param myHighestBid 本人在本场已被接受的最高整数积分报价，尚未出价时为空
 * @param minNextBidAmount 下一笔允许的最低整数积分报价，最高价加步长溢出时为空
 * @param canBid 查询时本人是否满足场次开放、身份、信誉和最低追加担保条件
 * @param ineligibleReason 首项未满足的出价条件说明，当前可以出价时为空
 */
public record BidEligibility(
        boolean telegramBound,
        long reputationScore,
        long availablePoints,
        long myFrozenPoints,
        @Nullable Long myHighestBid,
        @Nullable Long minNextBidAmount,
        boolean canBid,
        @Nullable String ineligibleReason) {}
