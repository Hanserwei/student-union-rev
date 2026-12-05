package com.studentunion.identity.application.profile;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/**
 * 邀请人可见的单条归因信息。展示名已脱敏。
 *
 * @param maskedDisplayName 被邀请人的脱敏昵称，仅展示首字符和掩码
 * @param telegramBound 被邀请人的账号目前是否仍绑定 Telegram
 * @param createdAt 该邀请关系建立的 UTC 时间
 * @param qualifiedAt 邀请首次生效的 UTC 时间，尚未满足资格条件时为空
 */
public record InviteRecord(
        String maskedDisplayName,
        boolean telegramBound,
        Instant createdAt,
        @Nullable Instant qualifiedAt) {}
