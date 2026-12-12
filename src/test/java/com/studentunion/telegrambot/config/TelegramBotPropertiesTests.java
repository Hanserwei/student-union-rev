package com.studentunion.telegrambot.config;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@DisplayName("Telegram 配置与脱敏")
class TelegramBotPropertiesTests {
    @Test
    @DisplayName("缺少外部配置时所有功能默认关闭，接收方式为 Webhook")
    void disabledByDefault() {
        TelegramBotProperties properties = properties(Map.of());

        assertThat(properties.enabled()).isFalse();
        assertThat(properties.mode()).isEqualTo(TelegramBotMode.WEBHOOK);
        assertThat(properties.speech().enabled()).isFalse();
        assertThat(properties.speech().groupIds()).isEmpty();
        assertThat(properties.notifications().enabled()).isFalse();
        assertThat(properties.notifications().broadcastChannelId()).isNull();
        assertThat(properties.healthAlerts().enabled()).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"0", "123"})
    @DisplayName("公开频道不得误配成私人账号或零标识")
    void rejectsPrivateBroadcastTarget(String id) {
        assertThatThrownBy(() -> properties(Map.of("app.telegram-bot.notifications.broadcast-channel-id", id)))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("整体和嵌套配置的字符串均不携带明文密钥")
    void redactsBothSecrets() {
        TelegramBotProperties properties = properties(Map.of(
                "app.telegram-bot.bot-token", "private-api-token",
                "app.telegram-bot.webhook.secret-token", "private-hook-token"));

        assertThat(properties.toString()).doesNotContain("private-api-token", "private-hook-token");
        assertThat(properties.webhook().toString()).doesNotContain("private-hook-token");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://api.example.org", "https://api.example.org?key=abc", "https://a@api.example.org"})
    @DisplayName("携带密钥的请求拒绝使用明文或混入凭据、查询的基址")
    void rejectsUnsafeBase(String base) {
        assertThatThrownBy(() -> properties(Map.of("app.telegram-bot.api-base-url", base)))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"webhook", "polling"})
    @DisplayName("启用任一交互入口都必须提供出站凭据")
    void requiresOutboundToken(String mode) {
        assertThatThrownBy(() -> properties(Map.of("app.telegram-bot.enabled", "true", "app.telegram-bot.mode", mode)))
                .hasRootCauseInstanceOf(IllegalArgumentException.class);
    }
}
