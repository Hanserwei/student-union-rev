package com.studentunion.auction.api;

import java.math.BigInteger;
import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 场次操作前的核对信息。取消后仍保留历史出价，持仓汇总只反映尚未释放的担保。
 *
 * @param auctionId 竞拍场次的稳定标识
 * @param title 会员可见的场次标题
 * @param status 场次生命周期状态，到期待交割时仍为 ACTIVE
 * @param version 读取时的场次版本，提交操作时须原样回传
 * @param startingPrice 首次出价须达到的整数积分
 * @param highestBidAmount 本场最高出价的整数积分，无人出价时为空
 * @param bidCount 已接受的有效出价笔数
 * @param heldCount 仍有冻结持仓的会员人数
 * @param heldPointsTotal 本场尚未释放的整数积分合计，保留跨会员汇总的完整精度
 * @param startsAt 允许开始出价的 UTC 时刻
 * @param scheduledEndsAt 未计入延时的原定 UTC 截止时刻
 * @param effectiveEndsAt 包含全部延时的实际 UTC 截止时刻
 */
public record AuctionDetailSnapshot(
        UUID auctionId,
        String title,
        String status,
        long version,
        long startingPrice,
        @Nullable Long highestBidAmount,
        int bidCount,
        long heldCount,
        BigInteger heldPointsTotal,
        Instant startsAt,
        Instant scheduledEndsAt,
        Instant effectiveEndsAt) {}
