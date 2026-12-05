package com.studentunion.auction.application.browse;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import com.studentunion.auction.domain.AuctionStatus;

/**
 * 场次公开摘要；biddable 表示当前时间允许受理出价，个人资格另行校验。
 *
 * @param id 大厅卡片所指向的拍卖场次标识
 * @param title 向会员展示的拍卖场次标题，必须含非空白文字
 * @param coverUrl 场次封面的 HTTPS 地址，未设置封面时为空
 * @param startingPrice 首次出价允许的最低整数积分，必须大于零
 * @param minBidIncrement 已有出价后每次必须增加的最少整数积分，必须大于零
 * @param highestBidAmount 本场已接受的最高报价，单位为整数积分，尚无出价时为空
 * @param bidCount 本场已接受的有效出价笔数，同一会员多次加价分别计数
 * @param startsAt 允许开始出价的 UTC 时刻，包含该时刻
 * @param effectiveEndsAt 累计延时后的 UTC 截止时刻，到达该时刻即停止接受出价
 * @param status 拍卖场次的生命周期状态，决定能否开放出价或办理交割
 * @param biddable 场次已上架且当前时间位于出价窗口内，个人资格需另外核验
 */
public record AuctionCard(
        UUID id,
        String title,
        @Nullable String coverUrl,
        long startingPrice,
        long minBidIncrement,
        @Nullable Long highestBidAmount,
        int bidCount,
        Instant startsAt,
        Instant effectiveEndsAt,
        AuctionStatus status,
        boolean biddable) {}
