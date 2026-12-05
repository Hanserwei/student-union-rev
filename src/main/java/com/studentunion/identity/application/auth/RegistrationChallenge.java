package com.studentunion.identity.application.auth;

import org.jspecify.annotations.Nullable;

/**
 * 注册页面可公开的挑战配置。关闭时站点键与动作均为空；chinaEndpoint 仅在启用中国区组件时为真。
 *
 * @param enabled 本次注册是否要求通过 Turnstile 挑战
 * @param siteKey 浏览器渲染挑战所需的公开站点键，关闭挑战时为空
 * @param action 服务端接受的注册挑战动作标识，关闭挑战时为空
 * @param chinaEndpoint 启用时是否使用中国区域的 Turnstile 入口
 */
public record RegistrationChallenge(
        boolean enabled,
        @Nullable String siteKey,
        @Nullable String action,
        boolean chinaEndpoint) {
    /** 注册挑战专属动作，服务端核对供应商签发的值。 */
    public static final String ACTION = "register";
}
