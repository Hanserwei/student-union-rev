package com.studentunion.identity.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/**
 * 管理端须回传目标账号版本及重置原因，明文口令只供编码器使用。
 *
 * @param newPassword 管理员为目标账号设置的新密码，至少 8 位并含字母与数字，UTF-8 最多 72 字节
 * @param expectedVersion 读取目标账号时取得的非负版本号，用于阻止过时的密码重置
 * @param reason 管理员重置密码的审计原因，必填、非空白，最多 500 个字符
 */
record ResetPasswordRequest(
        @NotNull String newPassword,
        @NotNull @PositiveOrZero Long expectedVersion,
        @NotBlank @Size(max = 500) String reason) {
    @Override
    public String toString() {
        return "ResetPasswordRequest[redacted]";
    }
}
