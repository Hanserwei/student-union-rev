package com.studentunion.identity.application.auth;

import org.jspecify.annotations.Nullable;

import com.studentunion.identity.application.telegram.TelegramProfile;

/**
 * Telegram 登录结果。首次登录需出示一次性回流令牌完成注册。
 *
 * @param signedIn 已绑定账号的登录结果，需要继续注册时为空
 * @param pendingToken 待注册用户认领 Telegram 身份的一次性令牌，已登录时为空
 * @param profile 用于注册回显的已验签 Telegram 资料，已登录时为空
 */
public record TelegramSignIn(
        @Nullable SignedIn signedIn,
        @Nullable String pendingToken,
        @Nullable TelegramProfile profile) {
    @Override
    public String toString() {
        return "TelegramSignIn[redacted]";
    }
}
