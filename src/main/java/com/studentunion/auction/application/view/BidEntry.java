package com.studentunion.auction.application.view;

import java.time.Instant;

/**
 * 榜单中一次有效出价及其公开参与者资料。
 *
 * @param bidder 出价会员的公开展示资料，昵称经过脱敏
 * @param bidAmount 服务端已接受的整数积分报价总额，包含本人此前在本场冻结的部分
 * @param placedAt 服务端受理这次有效出价的 UTC 时刻
 */
public record BidEntry(
        PublicBidder bidder,
        long bidAmount,
        Instant placedAt) {}
