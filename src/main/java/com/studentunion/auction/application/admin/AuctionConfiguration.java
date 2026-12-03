package com.studentunion.auction.application.admin;

import java.time.Instant;
import org.jspecify.annotations.Nullable;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.shared.domain.ExternalUrl;

/** 一次运营编辑的完整拍品和时间配置。省略规则时新建沿用默认值，修订沿用原值。 */
public record AuctionConfiguration(String title, String itemDescription, String rulesText, String noticeText,
        @Nullable ExternalUrl coverUrl, @Nullable AuctionRules rules, Instant startsAt, Instant scheduledEndsAt) {}
