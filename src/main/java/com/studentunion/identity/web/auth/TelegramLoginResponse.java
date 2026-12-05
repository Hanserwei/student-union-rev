package com.studentunion.identity.web.auth;

import org.jspecify.annotations.Nullable;

import com.studentunion.identity.application.profile.AccountSummary;

/**
 * 登录成功时返回站内摘要，首次登录时只展示已签名的昵称与头像。
 *
 * @param status LOGGED_IN 表示已建立会话，REGISTRATION_REQUIRED 表示须继续注册
 * @param user 本次已登录的账号摘要，需要继续注册时为空
 * @param pendingTelegramToken 继续注册时提交的一次性 Telegram 令牌，已登录时为空
 * @param displayName 需要注册时回显的 Telegram 展示名，已登录时为空
 * @param avatarUrl 需要注册时回显的 Telegram 头像地址，未提供头像或已登录时为空
 */
record TelegramLoginResponse(
        String status,
        @Nullable AccountSummary user,
        @Nullable String pendingTelegramToken,
        @Nullable String displayName,
        @Nullable String avatarUrl) {
    @Override
    public String toString() {
        return "TelegramLoginResponse[redacted]";
    }
}
