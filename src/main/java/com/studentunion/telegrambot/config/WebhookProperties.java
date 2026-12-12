package com.studentunion.telegrambot.config;

import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 入站共享密钥与出站访问令牌分开配置。
 * @param secretToken 由部署方和 Telegram 共享的请求头密钥，空串禁用入口
 */
public record WebhookProperties(@DefaultValue("") String secretToken) {
    @Override
    public String toString() {
        return "WebhookProperties[redacted]";
    }
}
