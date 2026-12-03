package com.studentunion.identity.web.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

import com.studentunion.identity.application.auth.Registration;

/** 注册输入只在请求生命周期内携带明文凭据。 */
record RegisterRequest(@NotBlank @Pattern(regexp = "[\\p{L}\\p{N}_.-]{3,32}") String username,
        @NotBlank @Size(max = 72) String password, @NotBlank @Size(max = 72) String confirmPassword,
        @Nullable @Size(max = 32) String inviteCode, @Nullable @Size(max = 128) String pendingTelegramToken,
        @Nullable @Size(max = 8192) String captchaToken) {
    Registration command() {
        return new Registration(username, password, confirmPassword, inviteCode, pendingTelegramToken, captchaToken);
    }
    @Override
    public String toString() {
        return "RegisterRequest[redacted]";
    }
}
