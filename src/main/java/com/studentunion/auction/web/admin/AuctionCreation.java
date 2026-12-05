package com.studentunion.auction.web.admin;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.auction.application.admin.AuctionConfiguration;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.shared.domain.PublicMediaUrl;

/**
 * 新建请求省略规则时采用默认值，省略状态时保存为待上架。
 *
 * @param title 向会员展示的拍卖场次标题，必须含非空白文字
 * @param itemDescription 向参拍会员展示的拍品说明正文
 * @param rulesText 运营方随场次发布的竞价规则说明
 * @param noticeText 会员参与出价前可阅读的场次须知
 * @param coverUrl 场次封面的公开媒体地址，未设置封面时为空
 * @param rules 场次竞价与中标规则，省略时采用系统默认规则
 * @param startsAt 允许开始出价的 UTC 时刻，包含该时刻
 * @param scheduledEndsAt 场次原定的 UTC 截止时刻，必须晚于开拍时间
 * @param initialStatus 创建时可选 SCHEDULED 或 ACTIVE，省略时为 SCHEDULED
 * @param expectedVersion 创建时可省略或传零，其他版本值触发创建冲突
 */
record AuctionCreation(
        @NotBlank String title,
        @NotNull String itemDescription,
        @NotNull String rulesText,
        @NotNull String noticeText,
        @Nullable String coverUrl,
        @Nullable AuctionRules rules,
        @NotNull Instant startsAt,
        @NotNull Instant scheduledEndsAt,
        @Schema(implementation = String.class, allowableValues = {"SCHEDULED", "ACTIVE"}, defaultValue = "SCHEDULED")
        @Nullable AuctionStatus initialStatus,
        @Nullable Long expectedVersion) {
    AuctionConfiguration configuration() {
        return new AuctionConfiguration(title, itemDescription, rulesText, noticeText,
                coverUrl == null ? null : new PublicMediaUrl(coverUrl), rules, startsAt, scheduledEndsAt);
    }
}
