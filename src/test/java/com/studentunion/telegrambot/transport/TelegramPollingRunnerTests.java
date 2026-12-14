package com.studentunion.telegrambot.transport;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.TelegramUpdateDispatcher;
import com.studentunion.telegrambot.state.BotPollingCursorRepository;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@DisplayName("Telegram 长轮询生命周期与断点")
class TelegramPollingRunnerTests {
    private final TelegramBotProperties config = properties(Map.of("app.telegram-bot.enabled", "true",
            "app.telegram-bot.mode", "polling", "app.telegram-bot.bot-token", "test"));
    private final TelegramApiClient api = mock();
    private final TelegramUpdateDispatcher dispatcher = mock();
    private final BotPollingCursorRepository cursors = mock();
    private final TelegramPollingRunner runner = new TelegramPollingRunner(config, api, dispatcher, cursors);

    @ParameterizedTest
    @CsvSource({"false,webhook,0", "false,polling,0", "true,webhook,0", "true,polling,1"})
    @DisplayName("只有启用且选择 polling 才装配轮询器")
    void requiresBothSwitches(boolean enabled, String mode, int expected) {
        new ApplicationContextRunner().withUserConfiguration(TelegramPollingRunner.class)
                .withPropertyValues("app.telegram-bot.enabled=" + enabled, "app.telegram-bot.mode=" + mode)
                .withBean(TelegramBotProperties.class, () -> config)
                .withBean(TelegramApiClient.class, () -> api)
                .withBean(TelegramUpdateDispatcher.class, () -> dispatcher)
                .withBean(BotPollingCursorRepository.class, () -> cursors)
                .run(context -> assertThat(context.getBeansOfType(TelegramPollingRunner.class)).hasSize(expected));
    }

    @Test
    @DisplayName("按顺序确认成功项，失败项及其后续项留给下一次拉取")
    void commitsOnlyAfterDispatch() {
        var first = new TelegramUpdate(10, null, null);
        var failed = new TelegramUpdate(12, null, null);
        var next = new TelegramUpdate(13, null, null);
        when(cursors.nextOffset("default")).thenReturn(10L);
        when(api.getUpdates(10)).thenReturn(List.of(first, failed, next));
        doThrow(new IllegalStateException("模拟中断")).when(dispatcher).dispatch(failed);

        assertThatThrownBy(runner::pollOnce).isInstanceOf(IllegalStateException.class);

        InOrder order = inOrder(dispatcher, cursors);
        order.verify(dispatcher).dispatch(first);
        order.verify(cursors).advance("default", 10);
        order.verify(dispatcher).dispatch(failed);
        verify(cursors, never()).advance("default", 12);
        verify(dispatcher, never()).dispatch(next);
    }

    @Test
    @DisplayName("使用虚拟线程等待更新，关闭时中断在途等待")
    void interruptsVirtualThread() throws Exception {
        var started = new CompletableFuture<Boolean>();
        var stopped = new CountDownLatch(1);
        when(api.getUpdates(0)).thenAnswer(_ -> {
            started.complete(Thread.currentThread().isVirtual());
            try {
                new CountDownLatch(1).await();
            } catch (InterruptedException interrupted) {
                stopped.countDown();
                Thread.currentThread().interrupt();
            }
            return List.of();
        });

        runner.start();
        try {
            assertThat(started.get(5, TimeUnit.SECONDS)).isTrue();
        } finally {
            runner.stop();
        }
        assertThat(stopped.await(5, TimeUnit.SECONDS)).isTrue();
    }
}
