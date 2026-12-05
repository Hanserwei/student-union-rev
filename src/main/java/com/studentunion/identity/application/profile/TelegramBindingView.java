package com.studentunion.identity.application.profile;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * 本人可见的 Telegram 绑定状态及已验证资料。
 *
 * @param bound 本人是否已绑定 Telegram
 * @param username Telegram 用户名，未绑定或未设置用户名时为空
 * @param displayName 绑定时核验的 Telegram 展示名，未绑定时为空
 * @param avatarUrl 绑定身份中的头像地址，未绑定或未提供头像时为空
 * @param verifiedAt 最近保存的 Telegram 核验时间（UTC），未绑定时为空
 */
public record TelegramBindingView(
        boolean bound,
        @Nullable String username,
        @Nullable String displayName,
        @Nullable String avatarUrl,
        @Nullable Instant verifiedAt) {}
