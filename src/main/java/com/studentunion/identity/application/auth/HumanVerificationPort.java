package com.studentunion.identity.application.auth;

import org.jspecify.annotations.Nullable;

/** 注册人机验证供应商的替换端口。调用方只传服务器信任的连接地址。 */
public interface HumanVerificationPort {
    /** 验证注册请求；无法确认时抛出安全的业务错误。 */
    void verifyRegistration(@Nullable String captchaToken, String clientIp);
}
