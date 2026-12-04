package com.studentunion.identity.application.bootstrap;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** 运维可显式开启一次性建号，未开启时无需提供凭据。配置对象的调试输出不包含身份信息。 */
@ConfigurationProperties("app.identity.bootstrap-admin")
public record AdminBootstrapProperties(@DefaultValue("false") boolean enabled, @Nullable String username,
        @Nullable String password) {
    @Override
    public String toString() {
        return "AdminBootstrapProperties[enabled=" + enabled + "]";
    }
}
