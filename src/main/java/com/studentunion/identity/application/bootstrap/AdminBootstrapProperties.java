package com.studentunion.identity.application.bootstrap;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 运维可显式开启一次性建号，未开启时无需提供凭据。配置对象的调试输出不包含身份信息。
 *
 * @param enabled 是否在全库尚无管理员时执行一次性建号，默认为关闭
 * @param username 首次管理员的登录用户名，关闭引导时可为空，开启时必填
 * @param password 首次管理员的明文初始密码，关闭引导时可为空，开启时须符合账号密码策略
 */
@ConfigurationProperties("app.identity.bootstrap-admin")
public record AdminBootstrapProperties(
        @DefaultValue("false") boolean enabled,
        @Nullable String username,
        @Nullable String password) {
    @Override
    public String toString() {
        return "AdminBootstrapProperties[enabled=" + enabled + "]";
    }
}
