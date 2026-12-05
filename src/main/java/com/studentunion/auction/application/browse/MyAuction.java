package com.studentunion.auction.application.browse;

import org.jspecify.annotations.Nullable;
import com.studentunion.auction.application.view.Qualification;

/**
 * 仅属于当前会员的场内最高价、冻结余额及结算所得资格。
 *
 * @param session 本次查询涉及的场次摘要，含价格、截止时刻与开放状态
 * @param myHighestBid 当前会员在本场已被接受的最高整数积分报价
 * @param myFrozenPoints 当前会员在本场尚未释放的担保积分，未参拍或已释放时为零
 * @param settlementState 个人担保的处理结果，HELD 表示冻结中，SETTLED_WINNER 表示中标核销，REFUNDED 表示已退回
 * @param qualification 本人实际获发的中标资格，尚未交割或未获资格时为空
 */
public record MyAuction(
        AuctionCard session,
        long myHighestBid,
        long myFrozenPoints,
        String settlementState,
        @Nullable Qualification qualification) {}
