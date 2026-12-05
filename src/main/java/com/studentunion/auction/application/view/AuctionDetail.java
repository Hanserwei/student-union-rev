package com.studentunion.auction.application.view;

import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;
import com.studentunion.auction.application.browse.AuctionCard;
import com.studentunion.auction.domain.AuctionRules;

/**
 * 本场详情、延时预算、出价榜和会员专属资格快照。
 *
 * @param session 本次查询涉及的场次摘要，含价格、截止时刻与开放状态
 * @param itemDescription 向参拍会员展示的拍品说明正文
 * @param rulesText 运营方随场次发布的竞价规则说明
 * @param noticeText 会员参与出价前可阅读的场次须知
 * @param rules 决定起拍价、加价步长、延时和中标资格的场次规则
 * @param scheduledEndsAt 场次原定的 UTC 截止时刻，必须晚于开拍时间
 * @param totalExtendedSeconds 场次因临近截止出价已累计增加的秒数，上限为规则中的总延时预算
 * @param remainingExtensionSeconds 场次仍可因临近截止出价而延长的最大秒数，预算用尽时为零
 * @param bids 按整数积分报价降序展示的前十笔出价，尚无出价时为空列表
 * @param winner 已完成交割并获发资格的中标人，尚未发放资格时为空
 * @param eligibility 根据查询时刻、本人身份和可用资金计算的出价资格
 */
public record AuctionDetail(
        AuctionCard session,
        String itemDescription,
        String rulesText,
        String noticeText,
        AuctionRules rules,
        Instant scheduledEndsAt,
        int totalExtendedSeconds,
        int remainingExtensionSeconds,
        List<BidEntry> bids,
        @Nullable AuctionWinner winner,
        BidEligibility eligibility) {}
