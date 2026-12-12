package com.studentunion.telegrambot.handler;

import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;

@DisplayName("Telegram 处理器文本工具")
class BotTextFormatterTests {
    @Test
    @DisplayName("截断保留完整 Unicode 码点并计入省略号")
    void truncatesCodePoints() {
        assertThat(BotTextFormatter.truncate("🌲中文", 2)).isEqualTo("🌲…");
    }

    @Test
    @DisplayName("MarkdownV2 保留字符和反斜线逐一转义")
    void escapesMarkdown() {
        assertThat(BotTextFormatter.escapeMarkdown("*a_[b]\\.")).isEqualTo("\\*a\\_\\[b\\]\\\\\\.");
    }

    @Test
    @DisplayName("HTML 不会把动态文本解析为标签")
    void escapesHtml() {
        assertThat(BotTextFormatter.escapeHtml("<b>&\"")).isEqualTo("&lt;b&gt;&amp;&quot;");
    }

    @Test
    @DisplayName("管理台链接保留部署目录并对路径值编码")
    void buildsConsoleLink() {
        var links = new ConsoleLinkBuilder(properties(Map.of(
                "app.telegram-bot.console-base-url", "https://console.example.org/admin/")));

        assertThat(links.link("review", "a/b")).contains("https://console.example.org/admin/review/a%2Fb");
    }
}
