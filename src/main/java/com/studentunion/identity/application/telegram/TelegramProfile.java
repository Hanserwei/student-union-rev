package com.studentunion.identity.application.telegram;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/** 经签名校验的外部资料。authDate 是供应商的秒级签发时间，供更新照片时比较新旧。 */
public record TelegramProfile(String externalUserId, @Nullable String username, String displayName,
        @Nullable String avatarUrl, Instant authDate) {}
