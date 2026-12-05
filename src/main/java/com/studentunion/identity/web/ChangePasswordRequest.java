package com.studentunion.identity.web;

import jakarta.validation.constraints.NotNull;

/**
 * 本人改密的三次输入仅用于当前请求，调试输出屏蔽全部口令。
 *
 * @param currentPassword 用于核验本人身份的当前明文密码
 * @param newPassword 本人设定的新密码，至少 8 位并含字母与数字，UTF-8 最多 72 字节
 * @param confirmNewPassword 再次输入的新密码，须与 newPassword 一致
 */
record ChangePasswordRequest(
        @NotNull String currentPassword,
        @NotNull String newPassword,
        @NotNull String confirmNewPassword) {
    @Override
    public String toString() {
        return "ChangePasswordRequest[redacted]";
    }
}
