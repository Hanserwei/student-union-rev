package com.studentunion.identity.web.auth;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * 普通登录请求，错误响应与日志均排除输入的账号凭据。
 *
 * @param username 密码登录使用的账号名，请求字段最多 128 个字符
 * @param password 用于比对密码摘要的明文密码，请求字段最多 1024 个字符
 */
record LoginRequest(
        @NotNull @Size(max = 128) String username,
        @NotNull @Size(max = 1024) String password) {
    @Override
    public String toString() {
        return "LoginRequest[redacted]";
    }
}
