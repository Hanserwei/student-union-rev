package com.studentunion.auction.api;

import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 运营列表的一行场次摘要。判断已上架场次是否到期须同时核对实际截止时刻。
 *
 * @param auctionId 竞拍场次的稳定标识
 * @param title 会员可见的场次标题
 * @param status 场次生命周期状态，到期待交割时仍为 ACTIVE
 * @param version 列表读取时的场次版本，写入时作为预期版本
 * @param highestBidAmount 本场最高出价的整数积分，无人出价时为空
 * @param bidCount 已接受的出价笔数，同一人多次出价分别计数
 * @param bidderCount 去重参拍人数，包含已退款和已核销的历史持仓
 * @param startsAt 允许开始出价的 UTC 时刻
 * @param effectiveEndsAt 包含延时的 UTC 截止时刻，到达该时刻即停止接受出价
 */
public record AuctionBrief(
        UUID auctionId,
        String title,
        String status,
        long version,
        @Nullable Long highestBidAmount,
        int bidCount,
        long bidderCount,
        Instant startsAt,
        Instant effectiveEndsAt) {}
