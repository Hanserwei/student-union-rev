package com.studentunion.telegrambot.config;

import java.net.URI;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

import com.studentunion.shared.domain.ExternalUrl;

/**
 * Bot 独立配置。仅在显式启用后接收外部更新，不读取站内登录组件的凭据。
 * @param enabled 是否允许接收和发送，默认关闭
 * @param mode 互斥的更新接收方式，默认 Webhook
 * @param botToken 出站 Bot API 密钥，空串表示未配置
 * @param apiBaseUrl Bot API 基址，默认 Telegram 官方 HTTPS 地址
 * @param consoleBaseUrl 站内管理台基址，空串时不生成链接
 * @param webhook Webhook 专用的入站密钥
 * @param polling 长轮询范围、等待及退避配置
 * @param interaction 私聊按钮和对话的生存期
 * @param speech 群发言采集范围和同步配额
 * @param notifications 业务通知开关
 * @param healthAlerts 健康检查及告警冷却参数
 */
@ConfigurationProperties("app.telegram-bot")
public record TelegramBotProperties(
        @DefaultValue("false") boolean enabled,
        @DefaultValue("WEBHOOK") TelegramBotMode mode,
        @DefaultValue("") String botToken,
        @DefaultValue("https://api.telegram.org") String apiBaseUrl,
        @DefaultValue("") String consoleBaseUrl,
        @DefaultValue WebhookProperties webhook,
        @DefaultValue PollingProperties polling,
        @DefaultValue InteractionProperties interaction,
        @DefaultValue SpeechProperties speech,
        @DefaultValue NotificationProperties notifications,
        @DefaultValue HealthAlertProperties healthAlerts) {

    /** @throws IllegalArgumentException 基址不合法，或启用轮询时缺少访问 Bot API 的凭据 */
    public TelegramBotProperties {
        // Bot API 令牌进入请求路径，只允许部署方明确指定的 HTTPS 服务接收。
        validateBaseUrl(apiBaseUrl);
        if (!consoleBaseUrl.isBlank()) {
            validateBaseUrl(consoleBaseUrl);
        }
        if (enabled && mode == TelegramBotMode.POLLING && botToken.isBlank()) {
            throw new IllegalArgumentException("启用 Telegram 轮询需要配置 bot-token");
        }
    }

    @Override
    public String toString() {
        return "TelegramBotProperties[enabled=" + enabled + ", mode=" + mode + "]";
    }

    private static void validateBaseUrl(String value) {
        URI uri = URI.create(new ExternalUrl(value).value());
        if (uri.getRawQuery() != null || uri.getRawFragment() != null) {
            throw new IllegalArgumentException("Telegram 基址不能包含查询或片段");
        }
    }
}
