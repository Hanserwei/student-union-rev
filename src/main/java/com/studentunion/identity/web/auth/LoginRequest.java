package com.studentunion.identity.web.auth;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 普通登录请求，错误响应与日志均排除输入的账号凭据。 */
record LoginRequest(@NotNull @Size(max = 128) String username, @NotNull @Size(max = 1024) String password) {
    @Override
    public String toString() {
        return "LoginRequest[redacted]";
    }
}
