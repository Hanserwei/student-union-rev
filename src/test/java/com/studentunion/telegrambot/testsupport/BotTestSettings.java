package com.studentunion.telegrambot.testsupport;

import java.util.Map;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import com.studentunion.telegrambot.config.TelegramBotProperties;

/** 让传输、客户端及处理器测试复用实际配置默认值。 */
public final class BotTestSettings {
    private BotTestSettings() {
    }

    /** 使用 Spring 绑定器读取少量显式配置，其他值均取生产代码默认值。 */
    public static TelegramBotProperties properties(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bindOrCreate("app.telegram-bot", TelegramBotProperties.class);
    }
}
