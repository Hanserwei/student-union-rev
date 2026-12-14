package com.studentunion.telegrambot.notification.delivery;

import java.time.Duration;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.DataAccessResourceFailureException;

import com.studentunion.auction.AuctionSettledEvent;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.security.ReviewCityDirectory;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramApiException;
import com.studentunion.telegrambot.client.TelegramText;

import static com.studentunion.telegrambot.testsupport.BotTestSettings.properties;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

@DisplayName("持久通知队列单个接收人的失败隔离")
class NotificationWorkerTests {
    private static final TelegramText CARD = new TelegramText("私聊提醒", null, null);
    private final NotificationOutbox outbox = mock();
    private final TelegramApiClient api = mock();
    private final TelegramOperatorLookup operators = mock();
    private final ReviewCityDirectory cities = mock();
    private final NotificationWorker worker = new NotificationWorker(outbox, api, mock(), mock(), operators, cities,
            properties(Map.of("app.telegram-bot.notifications.enabled", "true",
                    "app.telegram-bot.notifications.broadcast-channel-id", "-505")));
    private final PendingDelivery item = delivery(401, 1);

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    @DisplayName("频道发送结果未知时隔离该目标，继续处理交割私聊且日志不记录卡片")
    void isolatesTargets(CapturedOutput output) {
        PendingDelivery channel = delivery(-505, 1);
        when(outbox.claim()).thenReturn(Optional.of(channel)).thenReturn(Optional.of(item))
                .thenReturn(Optional.empty());
        when(operators.canNotify(401L, null)).thenReturn(true);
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
        when(operators.canNotify(401L, null)).thenReturn(true);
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

        verify(api, never()).sendMessage(401, CARD);
        verify(outbox).finish(item, "SKIPPED", Duration.ZERO);
    }

    @Test
    @DisplayName("分城收件人排队后被撤权，发送前只复核该收件人并跳过已失效任务")
    void skipsRevokedCity() {
        var city = new CityCode("cd");
        var review = new PendingDelivery(item.id(), item.claimId(), "review", item.eventId(), item.chatId(),
                city, null, null, CARD, 1);
        when(outbox.claim()).thenReturn(Optional.of(review)).thenReturn(Optional.empty());
        when(cities.enabledCities()).thenReturn(Set.of(city));
        when(operators.canNotify(item.chatId(), city)).thenReturn(false);

        worker.drain();

        verify(operators).canNotify(item.chatId(), city);
        verifyNoMoreInteractions(operators);
        verify(api, never()).sendMessage(item.chatId(), CARD);
        verify(outbox).finish(review, "SKIPPED", Duration.ZERO);
    }

    @Test
    @DisplayName("连续处在本地限流窗口时不认领任务")
    void pausesBeforeClaim() {
        when(api.coolingDown()).thenReturn(true);

        worker.drain();
        worker.drain();

        verifyNoInteractions(outbox);
    }

    @Test
    @DisplayName("第八次认领后才发生本地限流时退还尝试额度")
    void defersWithoutSpendingBudget() {
        PendingDelivery last = delivery(-505, 8);
        TelegramApiException cooldown = mock();
        when(cooldown.localCooldown()).thenReturn(true);
        when(cooldown.retryAfter()).thenReturn(Duration.ofSeconds(30));
        when(outbox.claim()).thenReturn(Optional.of(last));
        doThrow(cooldown).when(api).sendMessage(-505, CARD);

        worker.drain();

        verify(outbox).defer(last, Duration.ofSeconds(30));
        verify(outbox).claim();
    }

    @ParameterizedTest
    @ValueSource(ints = {429, 503})
    @DisplayName("真实第八次限流或服务端失败均转人工核对")
    void remoteFailureAtLimit(int code) {
        PendingDelivery last = delivery(-505, 8);
        TelegramApiException failure = mock();
        when(failure.statusCode()).thenReturn(code);
        when(failure.retryAfter()).thenReturn(Duration.ofSeconds(30));
        when(outbox.claim()).thenReturn(Optional.of(last)).thenReturn(Optional.empty());
        doThrow(failure).when(api).sendMessage(-505, CARD);

        worker.drain();

        verify(outbox).finish(last, "REVIEW", Duration.ZERO);
    }

    @Test
    @DisplayName("服务端第五次失败时按指数退避")
    void backsOffServerFailure() {
        PendingDelivery fifth = delivery(-505, 5);
        TelegramApiException failure = mock();
        when(failure.statusCode()).thenReturn(503);
        when(failure.retryAfter()).thenReturn(Duration.ZERO);
        when(outbox.claim()).thenReturn(Optional.of(fifth)).thenReturn(Optional.empty());
        doThrow(failure).when(api).sendMessage(-505, CARD);

        worker.drain();

        verify(outbox).finish(fifth, "READY", Duration.ofSeconds(32));
    }

    @Test
    @DisplayName("远端成功而状态回写失败时不安排重发，保留在途记录供清理器核对")
    void doesNotRetryCompletedSend() {
        when(outbox.claim()).thenReturn(Optional.of(item)).thenReturn(Optional.empty());
        when(operators.canNotify(401L, null)).thenReturn(true);
        doThrow(new DataAccessResourceFailureException("写入中断")).when(outbox).finish(item, "SENT", Duration.ZERO);

        assertThatThrownBy(worker::drain).isInstanceOf(DataAccessResourceFailureException.class);

        verify(api).sendMessage(401, CARD);
        verify(outbox).claim();
        verify(outbox).finish(item, "SENT", Duration.ZERO);
        verifyNoMoreInteractions(outbox);
    }

    private static PendingDelivery delivery(long chat, int attempts) {
        return new PendingDelivery(UUID.randomUUID(), UUID.randomUUID(), AuctionSettledEvent.class.getName(),
                UUID.randomUUID(), chat, null, null, null, CARD, attempts);
    }
}
