package com.studentunion.identity.application.profile;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/** 本人可见的 Telegram 绑定状态及已验证资料。 */
public record TelegramBindingView(boolean bound, @Nullable String username, @Nullable String displayName,
        @Nullable String avatarUrl, @Nullable Instant verifiedAt) {}
