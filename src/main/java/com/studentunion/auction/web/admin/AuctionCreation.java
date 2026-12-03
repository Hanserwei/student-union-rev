package com.studentunion.auction.web.admin;

import java.time.Instant;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.jspecify.annotations.Nullable;

import com.studentunion.auction.application.admin.AuctionConfiguration;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.shared.domain.ExternalUrl;

/** 新建请求省略规则时采用默认值，省略状态时保存为待上架。 */
record AuctionCreation(@NotBlank String title, @NotNull String itemDescription, @NotNull String rulesText,
        @NotNull String noticeText, @Nullable String coverUrl, @Nullable AuctionRules rules,
        @NotNull Instant startsAt, @NotNull Instant scheduledEndsAt,
        @Schema(implementation = String.class, allowableValues = {"SCHEDULED", "ACTIVE"}, defaultValue = "SCHEDULED")
        @Nullable AuctionStatus initialStatus, @Nullable Long expectedVersion) {
    AuctionConfiguration configuration() {
        return new AuctionConfiguration(title, itemDescription, rulesText, noticeText,
                coverUrl == null ? null : new ExternalUrl(coverUrl), rules, startsAt, scheduledEndsAt);
    }
}
