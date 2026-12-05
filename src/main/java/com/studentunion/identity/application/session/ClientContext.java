package com.studentunion.identity.application.session;

import org.jspecify.annotations.Nullable;

/**
 * 服务端连接取得的客户端地址和可选浏览器标识，仅用于会话审计。
 *
 * @param clientIp Servlet 提供的连接来源地址，用于记录签发会话的客户端
 * @param userAgent 签发请求携带的 User-Agent，请求未提供时为空
 */
public record ClientContext(String clientIp, @Nullable String userAgent) {}
