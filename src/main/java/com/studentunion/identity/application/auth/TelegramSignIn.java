package com.studentunion.identity.application.auth;

import org.jspecify.annotations.Nullable;

import com.studentunion.identity.application.telegram.TelegramProfile;

/** Telegram 登录结果。首次登录需出示一次性回流令牌完成注册。 */
public record TelegramSignIn(@Nullable SignedIn signedIn, @Nullable String pendingToken, @Nullable TelegramProfile profile) {
    @Override
    public String toString() {
        return "TelegramSignIn[redacted]";
    }
}
