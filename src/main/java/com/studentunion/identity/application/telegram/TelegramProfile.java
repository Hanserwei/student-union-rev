package com.studentunion.identity.application.telegram;

import org.jspecify.annotations.Nullable;

/** 经签名校验的外部资料；外部数字标识只在绑定边界内使用。 */
public record TelegramProfile(String externalUserId, @Nullable String username, String displayName,
        @Nullable String avatarUrl) {}
