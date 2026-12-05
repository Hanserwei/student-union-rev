package com.studentunion.auction.web.admin;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.auction.application.admin.AuctionConfiguration;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.shared.domain.PublicMediaUrl;

/**
 * 修订请求须回传最新版本，省略规则时保留已有规则。
 *
 * @param title 向会员展示的拍卖场次标题，必须含非空白文字
 * @param itemDescription 向参拍会员展示的拍品说明正文
 * @param rulesText 运营方随场次发布的竞价规则说明
 * @param noticeText 会员参与出价前可阅读的场次须知
 * @param coverUrl 场次封面的公开媒体地址，未设置封面时为空
 * @param rules 更新后的竞价与中标规则，省略时保留该场当前规则
 * @param startsAt 允许开始出价的 UTC 时刻，包含该时刻
 * @param scheduledEndsAt 场次原定的 UTC 截止时刻，必须晚于开拍时间
 * @param expectedVersion 管理员读取场次时取得的非负聚合版本，用于拒绝覆盖并发变更
 */
record AuctionRevision(
        @NotBlank String title,
        @NotNull String itemDescription,
        @NotNull String rulesText,
        @NotNull String noticeText,
        @Nullable String coverUrl,
        @Nullable AuctionRules rules,
        @NotNull Instant startsAt,
        @NotNull Instant scheduledEndsAt,
        @NotNull @PositiveOrZero Long expectedVersion) {
    AuctionConfiguration configuration() {
        return new AuctionConfiguration(title, itemDescription, rulesText, noticeText,
                coverUrl == null ? null : new PublicMediaUrl(coverUrl), rules, startsAt, scheduledEndsAt);
    }
}
