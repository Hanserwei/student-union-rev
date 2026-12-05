package com.studentunion.auction.application.admin;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.shared.domain.PublicMediaUrl;

/**
 * 一次运营编辑的完整拍品和时间配置。省略规则时新建沿用默认值，修订沿用原值。
 *
 * @param title 向会员展示的拍卖场次标题，必须含非空白文字
 * @param itemDescription 向参拍会员展示的拍品说明正文
 * @param rulesText 运营方随场次发布的竞价规则说明
 * @param noticeText 会员参与出价前可阅读的场次须知
 * @param coverUrl 场次封面的公开媒体地址，未设置封面时为空
 * @param rules 可选场次规则，创建时为空则采用默认配置，修订时为空则沿用现行规则
 * @param startsAt 允许开始出价的 UTC 时刻，包含该时刻
 * @param scheduledEndsAt 场次原定的 UTC 截止时刻，必须晚于开拍时间
 */
public record AuctionConfiguration(
        String title,
        String itemDescription,
        String rulesText,
        String noticeText,
        @Nullable PublicMediaUrl coverUrl,
        @Nullable AuctionRules rules,
        Instant startsAt,
        Instant scheduledEndsAt) {}
