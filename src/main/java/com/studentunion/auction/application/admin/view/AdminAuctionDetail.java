package com.studentunion.auction.application.admin.view;

import java.math.BigInteger;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionStatus;

/**
 * 场次运营快照。取消后保留历史领先者，实际中标人由资格发放记录确定。
 *
 * @param auctionId 出价、持仓和资格发放共同归属的拍卖场次标识
 * @param title 向会员展示的拍卖场次标题，必须含非空白文字
 * @param itemDescription 向参拍会员展示的拍品说明正文
 * @param rulesText 运营方随场次发布的竞价规则说明
 * @param noticeText 会员参与出价前可阅读的场次须知
 * @param coverUrl 场次封面的 HTTPS 地址，未设置封面时为空
 * @param rules 决定起拍价、加价步长、延时和中标资格的场次规则
 * @param status 拍卖场次的生命周期状态，决定能否开放出价或办理交割
 * @param startsAt 允许开始出价的 UTC 时刻，包含该时刻
 * @param scheduledEndsAt 场次原定的 UTC 截止时刻，必须晚于开拍时间
 * @param effectiveEndsAt 累计延时后的 UTC 截止时刻，到达该时刻即停止接受出价
 * @param totalExtendedSeconds 场次因临近截止出价已累计增加的秒数，上限为规则中的总延时预算
 * @param highestBidAmount 本场已接受的最高报价，单位为整数积分，尚无出价时为空
 * @param highestBidderUserId 产生本场最高报价的会员标识，尚无出价时为空
 * @param bidCount 本场已接受的有效出价笔数，同一会员多次加价分别计数
 * @param settledAt 场次完成到期交割的 UTC 时刻，尚未交割或已取消时为空
 * @param version 场次的持久化版本，后续管理写请求须原样回传
 * @param createdAt 场次首次入库的 UTC 时刻
 * @param modifiedAt 场次最近一次持久化变更的 UTC 时刻
 * @param heldCount 本场仍有待交割冻结持仓的会员人数
 * @param heldPointsTotal 本场各持仓尚未释放的整数积分之和，保留跨会员汇总的完整精度
 * @param refundedCount 本场已将冻结积分退回会员账户的持仓数
 * @param winnerUserId 已实际获发中标资格的会员标识，尚未发放或场次无中标人时为空
 * @param qualification 本场已发放的资格台账项，未交割、空场或取消时为空
 */
public record AdminAuctionDetail(
        UUID auctionId,
        String title,
        String itemDescription,
        String rulesText,
        String noticeText,
        @Nullable String coverUrl,
        AuctionRules rules,
        AuctionStatus status,
        Instant startsAt,
        Instant scheduledEndsAt,
        Instant effectiveEndsAt,
        int totalExtendedSeconds,
        @Nullable Long highestBidAmount,
        @Nullable UUID highestBidderUserId,
        int bidCount,
        @Nullable Instant settledAt,
        long version,
        Instant createdAt,
        Instant modifiedAt,
        long heldCount,
        BigInteger heldPointsTotal,
        long refundedCount,
        @Nullable UUID winnerUserId,
        @Nullable AuctionQualificationEntry qualification) {}
