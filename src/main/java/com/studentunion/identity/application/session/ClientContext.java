package com.studentunion.identity.application.session;

import org.jspecify.annotations.Nullable;

/** 服务端连接取得的客户端地址和可选浏览器标识，仅用于会话审计。 */
public record ClientContext(String clientIp, @Nullable String userAgent) {}
