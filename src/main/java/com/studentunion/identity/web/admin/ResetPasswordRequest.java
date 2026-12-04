package com.studentunion.identity.web.admin;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 管理端须回传目标账号版本及重置原因，明文口令只供编码器使用。 */
record ResetPasswordRequest(@NotNull String newPassword, @NotNull @PositiveOrZero Long expectedVersion,
        @NotBlank @Size(max = 500) String reason) {
    @Override
    public String toString() {
        return "ResetPasswordRequest[redacted]";
    }
}
