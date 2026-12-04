package com.studentunion.identity.domain.account;

import java.nio.charset.StandardCharsets;

import org.jspecify.annotations.Nullable;

import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ErrorCode;

/** 注册、改密和冷启动共用同一强度规则，按 UTF-8 字节校验 BCrypt 的输入上限。 */
public final class PasswordPolicy {
    private PasswordPolicy() {}

    /** 超长输入不能参与 BCrypt 比对，否则尾部差异可能被静默忽略。 */
    public static boolean fitsBcrypt(String password) {
        return password.length() <= 72 && password.getBytes(StandardCharsets.UTF_8).length <= 72;
    }

    /**
     * 新口令至少八位，含字母与数字。
     * @throws BusinessException 口令缺失、强度不足或超过 BCrypt 的字节上限
     */
    public static void requireStrong(@Nullable String password) {
        if (password == null || password.length() < 8 || !fitsBcrypt(password)
                || password.chars().noneMatch(Character::isLetter) || password.chars().noneMatch(Character::isDigit)) {
            throw new BusinessException(ErrorCode.VALIDATION_FAILED, "密码至少 8 位并包含字母和数字，最多 72 字节");
        }
    }
}
