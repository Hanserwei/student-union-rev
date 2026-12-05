package com.studentunion.identity.application.session;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 服务端会话与 Cookie 共用有效期。默认仅允许 HTTPS 传输。
 *
 * @param cookieName 用于读取及签发会话的 Cookie 名，默认 SU_SESSION
 * @param lifetime 服务端会话和 Cookie 共用的正整数秒有效期，默认 7 天
 * @param secure 是否要求 Cookie 仅通过 HTTPS 传输，默认为启用
 */
@ConfigurationProperties("app.identity.session")
public record IdentitySessionProperties(
        @DefaultValue("SU_SESSION") String cookieName,
        @DefaultValue("7d") Duration lifetime,
        @DefaultValue("true") boolean secure) {
    /** 只允许合法的 Cookie 名称及秒级正有效期。 */
    public IdentitySessionProperties {
        if (!cookieName.matches("[A-Za-z0-9_-]+") || lifetime.getSeconds() < 1 || lifetime.getNano() != 0) {
            throw new IllegalArgumentException("会话名称或有效期无效");
        }
    }
}
