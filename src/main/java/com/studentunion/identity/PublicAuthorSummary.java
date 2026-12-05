package com.studentunion.identity;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

/**
 * 跨模块作者白名单。用户标识仅用于服务端关联，公开报告的作者投影需再次裁剪。
 *
 * @param userId 作者的站内账号 UUID，用于服务端关联资料
 * @param displayName 作者当前公开昵称，匿名投影须按业务规则裁剪
 * @param avatarUrl 作者当前可展示的头像地址，为空表示未设置头像
 * @param telegramBound 作者账号当前是否已绑定 Telegram
 */
public record PublicAuthorSummary(
        UUID userId,
        String displayName,
        @Nullable ProfileAvatarUrl avatarUrl,
        boolean telegramBound) {

    /** 榜单和竞拍记录只展示昵称首字；按 Unicode 码点截取，避免破坏表情等补充字符。 */
    public String maskedDisplayName() {
        return displayName.isBlank() ? "***" : displayName.substring(0, displayName.offsetByCodePoints(0, 1)) + "***";
    }
}
