package com.studentunion.identity.web.auth;

import org.jspecify.annotations.Nullable;

import com.studentunion.identity.application.profile.AccountSummary;

/** 登录成功时返回站内摘要，首次登录时只展示已签名的昵称与头像。 */
record TelegramLoginResponse(String status, @Nullable AccountSummary user, @Nullable String pendingTelegramToken,
        @Nullable String displayName, @Nullable String avatarUrl) {
    @Override
    public String toString() {
        return "TelegramLoginResponse[redacted]";
    }
}
