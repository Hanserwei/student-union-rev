package com.studentunion.telegrambot.notification.delivery;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;

import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramApiException;
import com.studentunion.telegrambot.client.TelegramText;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("持久通知队列单个接收人的失败隔离")
class NotificationWorkerTests {
    private static final TelegramText CARD = new TelegramText("私聊提醒", null, null);
    private final NotificationOutbox outbox = mock();
    private final TelegramApiClient api = mock();
    private final TelegramOperatorLookup operators = mock();
    private final NotificationWorker worker = new NotificationWorker(outbox, api, mock(), operators, mock(),
            properties(Map.of("app.telegram-bot.notifications.enabled", "true",
                    "app.telegram-bot.notifications.broadcast-channel-id", "-505")));
    private final PendingDelivery item = new PendingDelivery(UUID.randomUUID(), UUID.randomUUID(), 401, null, null,
            CARD, 1);

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("频道发送结果未知时隔离该目标，继续处理交割私聊且日志不记录卡片")
    void isolatesTargets(CapturedOutput output) {
        var channel = new PendingDelivery(UUID.randomUUID(), item.eventId(), -505, null, null, CARD, 1);
        when(outbox.claim()).thenReturn(Optional.of(channel)).thenReturn(Optional.of(item))
                .thenReturn(Optional.empty());
        when(operators.activeAdminTelegramUserIds()).thenReturn(List.of(401L));
        doThrow(new IllegalStateException("private-contact")).when(api).sendMessage(-505, CARD);

        worker.drain();

        verify(outbox).finish(channel, "REVIEW", Duration.ZERO);
        verify(api).sendMessage(401, CARD);
        verify(outbox).finish(item, "SENT", Duration.ZERO);
        assertThat(output.getAll()).contains("通知发送失败").doesNotContain("private-contact", CARD.text());
    }

    @Test
    @DisplayName("远端指定等待时间长于本地退避时按远端时间延迟")
    void reschedulesRateLimit() {
        TelegramApiException rejected = mock();
        when(rejected.statusCode()).thenReturn(429);
        when(rejected.retryAfter()).thenReturn(Duration.ofSeconds(60));
        when(outbox.claim()).thenReturn(Optional.of(item));
        when(operators.activeAdminTelegramUserIds()).thenReturn(List.of(401L));
        doThrow(rejected).when(api).sendMessage(401, CARD);

        worker.drain();

        verify(outbox).finish(item, "READY", Duration.ofSeconds(60));
        verify(outbox).claim();
    }

    @Test
    @DisplayName("领取时已离开收件名单则跳过发送")
    void skipsRetiredRecipient() {
        when(outbox.claim()).thenReturn(Optional.of(item)).thenReturn(Optional.empty());

        worker.drain();

        verifyNoInteractions(api);
        verify(outbox).finish(item, "SKIPPED", Duration.ZERO);
    }
}
