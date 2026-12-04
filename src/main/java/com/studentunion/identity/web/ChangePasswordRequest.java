package com.studentunion.identity.web;

import jakarta.validation.constraints.NotNull;

/** 本人改密的三次输入仅用于当前请求，调试输出屏蔽全部口令。 */
record ChangePasswordRequest(@NotNull String currentPassword, @NotNull String newPassword,
        @NotNull String confirmNewPassword) {
    @Override
    public String toString() {
        return "ChangePasswordRequest[redacted]";
    }
}
