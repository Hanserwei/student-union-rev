package com.studentunion.identity.application.telegram;

import java.time.Duration;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Login Widget 专用的部署密钥及授权时窗。密钥只在服务端参与验签。
 *
 * @param botToken 验证 Login Widget 签名的服务端 Bot 密钥，为空表示未配置 Telegram 授权
 * @param authWindow 允许接受授权数据的正数时长，默认 300 秒，从 Telegram 签发时间算起
 */
@ConfigurationProperties("app.identity.telegram")
public record TelegramProperties(
        @Nullable String botToken,
        @DefaultValue("300s") Duration authWindow) {
    /** 窗口必须为正，避免误配置接受永久有效的回调。 */
    public TelegramProperties {
        if (authWindow.isNegative() || authWindow.isZero()) {
            throw new IllegalArgumentException("授权窗口必须为正");
        }
    }
    @Override
    public String toString() {
        return "TelegramProperties[redacted]";
    }
}
