package com.studentunion.identity.web.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import com.studentunion.identity.application.auth.Registration;

/**
 * 注册输入只在请求生命周期内携带明文凭据。
 *
 * @param username 登录用户名，限 3–32 个字母、数字、下划线、点或连字符
 * @param password 注册明文密码，至少 8 位并含字母与数字，UTF-8 最多 72 字节
 * @param confirmPassword 再次输入的明文密码，须与 password 一致
 * @param inviteCode 邀请人分享的注册码，最多 32 个字符，为空表示没有使用邀请码
 * @param pendingTelegramToken Telegram 注册回流的一次性令牌，最多 128 个字符，普通注册可为空
 * @param captchaToken Turnstile 应答令牌，最多 8192 个字符，启用挑战时须提供
 */
record RegisterRequest(
        @NotBlank @Pattern(regexp = "[\\p{L}\\p{N}_.-]{3,32}") String username,
        @NotBlank @Size(max = 72) String password,
        @NotBlank @Size(max = 72) String confirmPassword,
        @Nullable @Size(max = 32) String inviteCode,
        @Nullable @Size(max = 128) String pendingTelegramToken,
        @Nullable @Size(max = 8192) String captchaToken) {
    Registration command() {
        return new Registration(username, password, confirmPassword, inviteCode, pendingTelegramToken, captchaToken);
    }
    @Override
    public String toString() {
        return "RegisterRequest[redacted]";
    }
}
