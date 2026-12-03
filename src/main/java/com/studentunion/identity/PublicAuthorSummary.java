package com.studentunion.identity;

import java.util.UUID;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.domain.ExternalUrl;

/** 跨模块作者白名单。用户标识仅用于服务端关联，公开报告的作者投影需再次裁剪。 */
public record PublicAuthorSummary(UUID userId, String displayName, @Nullable ExternalUrl avatarUrl,
        boolean telegramBound) {}
