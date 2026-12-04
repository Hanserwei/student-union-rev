package com.studentunion.identity.application.auth;

import org.jspecify.annotations.Nullable;

/** 注册页面可公开的挑战配置。关闭时站点键与动作均为空；chinaEndpoint 仅在启用中国区组件时为真。 */
public record RegistrationChallenge(boolean enabled, @Nullable String siteKey, @Nullable String action, boolean chinaEndpoint) {
    /** 注册挑战专属动作，服务端核对供应商签发的值。 */
    public static final String ACTION = "register";
}
