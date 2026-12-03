package com.studentunion.identity.application.auth;

import java.nio.charset.StandardCharsets;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/** 已校验口令的注册命令。口令最长按 BCrypt 的 UTF-8 字节上限校验，避免静默截断。 */
public record Registration(String username, String password, String confirmPassword, @Nullable String inviteCode,
        @Nullable String pendingTelegramToken, @Nullable String captchaToken) {
    /** 缺少必填项、两次口令不一致或长度与强度不足时拒绝。 */
    public Registration {
        if (username == null || password == null || !password.equals(confirmPassword) || password.length() < 8
                || password.getBytes(StandardCharsets.UTF_8).length > 72 || password.chars().noneMatch(Character::isLetter)
                || password.chars().noneMatch(Character::isDigit)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "须填写用户名和相同的两次密码，密码至少 8 位并包含字母和数字，最多 72 字节");
        }
    }
    @Override
    public String toString() {
        return "Registration[redacted]";
    }
}
