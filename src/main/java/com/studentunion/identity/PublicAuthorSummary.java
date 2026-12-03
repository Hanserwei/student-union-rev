package com.studentunion.identity;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/** 跨模块作者白名单。用户标识仅用于服务端关联，公开报告的作者投影需再次裁剪。 */
public record PublicAuthorSummary(UUID userId, String displayName, @Nullable ExternalUrl avatarUrl,
        boolean telegramBound) {

    /** 榜单和竞拍记录只展示昵称首字；按 Unicode 码点截取，避免破坏表情等补充字符。 */
    public String maskedDisplayName() {
        return displayName.isBlank() ? "***" : displayName.substring(0, displayName.offsetByCodePoints(0, 1)) + "***";
    }
}
