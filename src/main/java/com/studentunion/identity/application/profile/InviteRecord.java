package com.studentunion.identity.application.profile;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/** 邀请人可见的单条归因信息。展示名已脱敏。 */
public record InviteRecord(String maskedDisplayName, boolean telegramBound, Instant createdAt,
        @Nullable Instant qualifiedAt) {}
