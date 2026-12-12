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
    @DisplayName("标题与正文中的可复制字段独立成对，不能把 code 嵌在加粗标签内")
    void avoidsNestedCode() {
        String uuid = "53572034-9278-4aa8-86b7-12b2319ba9f1";

        String html = BotTextFormatter.plainCard("场次 " + uuid + " 已结束\n时间 2026-01-01\n<未知>");

        assertThat(html).isEqualTo("<b>场次 </b><code>" + uuid + "</code><b> 已结束</b>"
                + "\n时间 <code>2026-01-01</code>\n&lt;未知&gt;");
    }

    @Test
    @DisplayName("管理台链接保留部署目录并对路径值编码")
    void buildsConsoleLink() {
        var links = new ConsoleLinkBuilder(properties(Map.of(
                "app.telegram-bot.console-base-url", "https://console.example.org/admin/")));

        assertThat(links.link("review", "a/b")).contains("https://console.example.org/admin/review/a%2Fb");
    }
}
