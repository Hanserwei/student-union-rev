package com.studentunion.identity.application.session;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 服务端会话与 Cookie 共用有效期。默认仅允许 HTTPS 传输。 */
@ConfigurationProperties("app.identity.session")
public record IdentitySessionProperties(@DefaultValue("SU_SESSION") String cookieName,
        @DefaultValue("7d") Duration lifetime, @DefaultValue("true") boolean secure) {
    /** 只允许合法的 Cookie 名称及秒级正有效期。 */
    public IdentitySessionProperties {
        if (!cookieName.matches("[A-Za-z0-9_-]+") || lifetime.getSeconds() < 1 || lifetime.getNano() != 0) {
            throw new IllegalArgumentException("会话名称或有效期无效");
        }
    }
}
