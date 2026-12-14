package com.studentunion.telegrambot.transport;

import java.time.Duration;

import jakarta.annotation.PreDestroy;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import com.studentunion.shared.web.trace.RequestIdFilter;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramApiException;
import com.studentunion.telegrambot.client.TelegramUpdate;
import com.studentunion.telegrambot.config.PollingProperties;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.TelegramUpdateDispatcher;
import com.studentunion.telegrambot.state.BotPollingCursorRepository;

/** 单 Bot 单实例顺序接收。业务处理与游标分开提交，处理器必须考虑确认前中断导致的重复交付。 */
@Component
@ConditionalOnBooleanProperty(prefix = "app.telegram-bot", name = "enabled")
@ConditionalOnProperty(prefix = "app.telegram-bot", name = "mode", havingValue = "polling")
class TelegramPollingRunner {
    private static final Logger log = LoggerFactory.getLogger(TelegramPollingRunner.class);

    private final PollingProperties polling;
    private final TelegramApiClient api;
    private final TelegramUpdateDispatcher dispatcher;
    private final BotPollingCursorRepository cursors;
    private volatile boolean stopping;
    private @Nullable Thread worker;

    TelegramPollingRunner(TelegramBotProperties properties, TelegramApiClient api,
            TelegramUpdateDispatcher dispatcher, BotPollingCursorRepository cursors) {
        this.polling = properties.polling();
        this.api = api;
        this.dispatcher = dispatcher;
        this.cursors = cursors;
    }

    /** 等待迁移及所有处理器就绪再开始接收，应用关闭时主动打断在途长请求。 */
    @EventListener(ApplicationReadyEvent.class)
    synchronized void start() {
        if (worker == null && !stopping) {
            worker = Thread.ofVirtual().name("telegram-bot-polling").start(this::run);
        }
    }

    @PreDestroy
    synchronized void stop() {
        stopping = true;
        if (worker != null) {
            worker.interrupt();
            try {
                worker.join(Duration.ofSeconds(10));
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** 先分发再确认，失败时终止本批，下一次从最后确认位置重读。 */
    void pollOnce() {
        long offset = cursors.nextOffset(polling.botKey());
        for (TelegramUpdate update : api.getUpdates(offset)) {
            if (stopping || Thread.currentThread().isInterrupted()) {
                return;
            }
            if (update.updateId() >= offset) {
                dispatcher.dispatch(update);
                cursors.advance(polling.botKey(), update.updateId());
                offset = Math.incrementExact(update.updateId());
            }
        }
    }

    private void run() {
        while (!stopping && !Thread.currentThread().isInterrupted()) {
            try {
                pollOnce();
            } catch (RuntimeException failure) {
                if (stopping || Thread.currentThread().isInterrupted()) {
                    return;
                }
                log.error("Telegram 轮询失败，将从上次确认位置重试，请求号 {}", RequestIdFilter.currentOrNew(), failure);
                try {
                    Duration delay = failure instanceof TelegramApiException apiFailure
                            && apiFailure.retryAfter().compareTo(polling.retryDelay()) > 0
                                    ? apiFailure.retryAfter()
                                    : polling.retryDelay();
                    Thread.sleep(delay);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }
    }
}
