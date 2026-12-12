package com.studentunion.telegrambot.notification;

import java.time.Instant;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.mockito.ArgumentCaptor;

import com.studentunion.catalog.ListingReferenceLookup;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;
import com.studentunion.telegrambot.notification.delivery.NotificationOutbox;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** 复用实际卡片和链接构建，通过队列端口断言提交的目标和内容，不依赖外部网络。 */
abstract class NotifierFixture {
    static final Instant NOW = Instant.parse("2026-05-01T12:00:00Z");
    static final String CONSOLE = "https://console.example.org/console";
    static final long CHANNEL = -1001234567890L;
    static final long ADMIN = 95;
    static final TelegramBotProperties ENABLED = properties(
            Map.of("app.telegram-bot.enabled", "true", "app.telegram-bot.bot-token", "test",
                    "app.telegram-bot.notifications.enabled", "true", "app.telegram-bot.console-base-url", CONSOLE));
    static final TelegramBotProperties DISABLED = properties(
            Map.of("app.telegram-bot.notifications.enabled", "true"));

    final TelegramOperatorLookup operators = mock();
    final ListingReferenceLookup listings = mock();
    final TelegramApiClient api = mock();
    final NotificationOutbox outbox = mock();
    final DomainEventNotifier notifier = notifier(ENABLED, CHANNEL);

    DomainEventNotifier notifier(TelegramBotProperties settings, @Nullable Long channel) {
        TelegramBotProperties channelSettings = properties(channel == null
                ? Map.of()
                : Map.of("app.telegram-bot.notifications.broadcast-channel-id", channel.toString()));
        var sender = new BotNotificationSender(api, new ConsoleLinkBuilder(settings),
                outbox, channelSettings);
        when(outbox.begin(any())).thenReturn(true);
        return new DomainEventNotifier(settings, operators, listings, sender, outbox);
    }

    TelegramText deliveredTo(long chatId) {
        ArgumentCaptor<TelegramText> content = ArgumentCaptor.forClass(TelegramText.class);
        verify(outbox).enqueue(any(), eq(chatId), content.capture());
        return content.getValue();
    }

    static void assertButton(TelegramText card, String path) {
        assertThat(card.replyMarkup()).isNotNull();
        InlineKeyboardButton button = card.replyMarkup().inlineKeyboard().getFirst().getFirst();
        assertThat(button.callbackData()).isNull();
        assertThat(button.url()).isEqualTo(CONSOLE + path);
    }
}
