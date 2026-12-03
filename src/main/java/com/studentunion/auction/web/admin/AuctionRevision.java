package com.studentunion.auction.web.admin;

import java.time.Instant;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import org.jspecify.annotations.Nullable;

import com.studentunion.auction.application.admin.AuctionConfiguration;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.shared.domain.ExternalUrl;

/** 修订请求须回传最新版本，省略规则时保留已有规则。 */
record AuctionRevision(@NotBlank String title, @NotNull String itemDescription, @NotNull String rulesText,
        @NotNull String noticeText, @Nullable String coverUrl, @Nullable AuctionRules rules,
        @NotNull Instant startsAt, @NotNull Instant scheduledEndsAt, @NotNull @PositiveOrZero Long expectedVersion) {
    AuctionConfiguration configuration() {
        return new AuctionConfiguration(title, itemDescription, rulesText, noticeText,
                coverUrl == null ? null : new ExternalUrl(coverUrl), rules, startsAt, scheduledEndsAt);
    }
}
