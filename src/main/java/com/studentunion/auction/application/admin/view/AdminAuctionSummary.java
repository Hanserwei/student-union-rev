package com.studentunion.auction.application.admin.view;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import com.studentunion.auction.domain.AuctionStatus;

/**
 * 场次列表按创建时间倒序；最高价在第一次出价前为空。
 *
 * @param auctionId 出价、持仓和资格发放共同归属的拍卖场次标识
 * @param title 向会员展示的拍卖场次标题，必须含非空白文字
 * @param status 拍卖场次的生命周期状态，决定能否开放出价或办理交割
 * @param startsAt 允许开始出价的 UTC 时刻，包含该时刻
 * @param scheduledEndsAt 场次原定的 UTC 截止时刻，必须晚于开拍时间
 * @param effectiveEndsAt 累计延时后的 UTC 截止时刻，到达该时刻即停止接受出价
 * @param highestBidAmount 本场已接受的最高报价，单位为整数积分，尚无出价时为空
 * @param bidCount 本场已接受的有效出价笔数，同一会员多次加价分别计数
 * @param version 场次的持久化版本，后续管理写请求须原样回传
 * @param createdAt 场次首次入库的 UTC 时刻
 */
public record AdminAuctionSummary(
        UUID auctionId,
        String title,
        AuctionStatus status,
        Instant startsAt,
        Instant scheduledEndsAt,
        Instant effectiveEndsAt,
        @Nullable Long highestBidAmount,
        int bidCount,
        long version,
        Instant createdAt) {}
