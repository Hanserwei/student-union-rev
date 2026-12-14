package com.studentunion.telegrambot.testsupport;

import java.util.Map;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.dao.OptimisticLockingFailureException;

import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.banner.BannerCardRenderer;
import com.studentunion.telegrambot.banner.BannerProperties;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.BotCardPresenter;
import com.studentunion.telegrambot.state.BotCallbackRepository;
import com.studentunion.telegrambot.state.BotCommitActions;

import static org.mockito.Mockito.mock;

/** 让传输、客户端及处理器测试复用实际配置默认值。 */
public final class BotTestSettings {
    private BotTestSettings() {
    }

    /** 单处理器测试固定走文字降级路径，图文交互另由装配测试覆盖。 */
    public static BotCardPresenter textCards(TelegramApiClient api, BotCallbackRepository callbacks) {
        return new BotCardPresenter(api, callbacks, new BannerProperties(false, null), mock(BannerCardRenderer.class));
    }

    /** 单处理器测试复用提交后的发送与冲突回复顺序，数据库回滚和收据由持久化测试独立验证。 */
    public static void deliver(Runnable action) {
        dispatch(() -> {
            action.run();
            return null;
        });
    }

    /** 只在处理器返回后执行排队动作。遇到拒绝时丢弃普通消息，仅发送已登记的刷新卡。 */
    static @Nullable String dispatch(Supplier<@Nullable String> action) {
        var pending = new BotCommitActions();
        String notice;
        try {
            notice = pending.capture(action);
        } catch (ConflictException | OptimisticLockingFailureException conflict) {
            if (pending.replyToConflict()) {
                return null;
            }
            throw conflict;
        }
        if (pending.hasBatch()) {
            pending.runBatch(() -> {
            });
        }
        pending.send();
        return notice;
    }

    /** 使用 Spring 绑定器读取少量显式配置，其他值均取生产代码默认值。 */
    public static TelegramBotProperties properties(Map<String, String> values) {
        return new Binder(new MapConfigurationPropertySource(values))
                .bindOrCreate("app.telegram-bot", TelegramBotProperties.class);
    }
}
