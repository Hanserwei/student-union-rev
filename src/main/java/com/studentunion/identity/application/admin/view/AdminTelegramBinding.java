package com.studentunion.identity.application.admin.view;

import java.time.Instant;

import org.jspecify.annotations.Nullable;

/** 已验签的 Telegram 绑定摘要，未绑定时身份字段均为空。 */
public record AdminTelegramBinding(boolean bound, @Nullable String externalUserId, @Nullable String username,
        @Nullable String displayName, @Nullable Instant verifiedAt) {}
