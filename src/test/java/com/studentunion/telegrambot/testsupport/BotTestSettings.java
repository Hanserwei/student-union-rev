package com.studentunion.telegrambot.testsupport;

import java.util.Map;

import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import com.studentunion.telegrambot.banner.BannerCardRenderer;
import com.studentunion.telegrambot.banner.BannerProperties;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.state.BotCallbackRepository;

import static org.mockito.Mockito.mock;

/** 让传输、客户端及处理器测试复用实际配置默认值。 */
public final class BotTestSettings {
    private BotTestSettings() {
    }

    /** 单处理器测试固定走文字降级路径，图文交互另由装配测试覆盖。 */
    public static BotCardPresenter textCards(TelegramApiClient api, BotCallbackRepository callbacks) {
        return new BotCardPresenter(api, callbacks, new BannerProperties(false, null), mock(BannerCardRenderer.class));
    }

    /** 使用 Spring 绑定器读取少量显式配置，其他值均取生产代码默认值。 */
    public static TelegramBotProperties properties(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bindOrCreate("app.telegram-bot", TelegramBotProperties.class);
    }
}
