package com.studentunion.telegrambot.notification;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;

import org.jspecify.annotations.Nullable;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.TaskScheduler;

import com.studentunion.catalog.ListingReferenceLookup;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.config.TelegramBotProperties;
import com.studentunion.telegrambot.handler.ConsoleLinkBuilder;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** 复用实际链接构建和投递逻辑，仅替换外部接口与调度器，避免测试接触真实 Telegram。 */
abstract class NotifierFixture {
    static final Instant NOW = Instant.parse("2026-05-01T12:00:00Z");
    static final String CONSOLE = "https://console.example.org/console";
    static final long CHANNEL = -1001234567890L;
    static final long ADMIN = 95;
    static final TelegramBotProperties ENABLED = properties(Map.of("app.telegram-bot.enabled", "true",
            "app.telegram-bot.notifications.enabled", "true", "app.telegram-bot.console-base-url", CONSOLE));
    static final TelegramBotProperties DISABLED = properties(
            Map.of("app.telegram-bot.notifications.enabled", "true"));

    final TelegramOperatorLookup operators = mock();
    final ListingReferenceLookup listings = mock();
    final TelegramApiClient api = mock();
    final TaskScheduler scheduler = mock();
    final DomainEventNotifier notifier = notifier(ENABLED, CHANNEL);

    DomainEventNotifier notifier(TelegramBotProperties settings, @Nullable Long channel) {
        TelegramBotProperties channelSettings = properties(channel == null
                ? Map.of()
                : Map.of("app.telegram-bot.notifications.broadcast-channel-id", channel.toString()));
        var sender = new BotNotificationSender(api, new ConsoleLinkBuilder(settings),
                Clock.fixed(NOW, ZoneOffset.UTC), scheduler, channelSettings);
        return new DomainEventNotifier(settings, operators, listings, sender);
    }

    TelegramText deliveredTo(long chatId) {
        ArgumentCaptor<TelegramText> content = ArgumentCaptor.forClass(TelegramText.class);
        verify(api).sendMessage(eq(chatId), content.capture());
        return content.getValue();
    }

    static void assertButton(TelegramText card, String path) {
        assertThat(card.replyMarkup()).isNotNull();
        InlineKeyboardButton button = card.replyMarkup().inlineKeyboard().getFirst().getFirst();
        assertThat(button.callbackData()).isNull();
        assertThat(button.url()).isEqualTo(CONSOLE + path);
    }
}
