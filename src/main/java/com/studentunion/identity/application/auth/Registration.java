package com.studentunion.identity.application.auth;

import org.jspecify.annotations.Nullable;

import com.studentunion.identity.domain.account.PasswordPolicy;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/**
 * 已校验口令的注册命令。口令最长按 BCrypt 的 UTF-8 字节上限校验，避免静默截断。
 *
 * @param username 新账号的登录用户名，允许 3–32 个字母、数字、下划线、点或连字符
 * @param password 新账号的明文密码，至少 8 位并含字母与数字，UTF-8 最多 72 字节
 * @param confirmPassword 再次输入的新密码，必须与首次输入一致
 * @param inviteCode 注册时使用的邀请码，为空表示无邀请人
 * @param pendingTelegramToken Telegram 注册回流的一次性令牌，为空表示本次不认领该绑定
 * @param captchaToken 注册挑战的应答令牌，未启用挑战时可省略，启用时须经服务端核验
 */
public record Registration(
        String username,
        String password,
        String confirmPassword,
        @Nullable String inviteCode,
        @Nullable String pendingTelegramToken,
        @Nullable String captchaToken) {
    /** 缺少必填项、两次口令不一致或长度与强度不足时拒绝。 */
    public Registration {
        PasswordPolicy.requireStrong(password);
        if (username == null || !password.equals(confirmPassword)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "须填写用户名和相同的两次密码，密码至少 8 位并包含字母和数字，最多 72 字节");
        }
    }
    @Override
    public String toString() {
        return "Registration[redacted]";
    }
}
