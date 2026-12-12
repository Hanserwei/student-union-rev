package com.studentunion.telegrambot.notification;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.auction.AuctionActivatedEvent;
import com.studentunion.shared.system.ModulithEventOpsService;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@ActiveProfiles("test")
@SpringBootTest(properties = {"app.telegram-bot.enabled=true", "app.telegram-bot.bot-token=test",
        "app.telegram-bot.notifications.enabled=true",
        "app.telegram-bot.notifications.broadcast-channel-id=-1009001"})
@DisplayName("Telegram 通知与 Modulith 发布完成状态")
class DomainEventNotifierPersistenceTests {
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    ApplicationEventPublisher publisher;
    @Autowired
    TransactionTemplate transaction;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    ModulithEventOpsService events;
    @MockitoBean
    TelegramApiClient api;

    @Test
    @DisplayName("提交后登记投递，重投同一事件只发送一次，未知远端结果保留待核对状态")
    void completesDespiteTelegramFailure() {
        Instant now = Instant.now();
        var activation = new AuctionActivatedEvent(UUID.randomUUID(), UUID.randomUUID(), "测试场", 100,
                now.plusSeconds(90), now);
        doThrow(new IllegalStateException()).when(api).sendMessage(eq(-1009001L), any(TelegramText.class));
        long completed = events.stats().completedLast24hCount();

        transaction.executeWithoutResult(_ -> publisher.publishEvent(activation));

        await().atMost(Duration.ofSeconds(10)).untilAsserted(
                () -> assertThat(events.stats().completedLast24hCount()).isEqualTo(completed + 1));
        transaction.executeWithoutResult(_ -> publisher.publishEvent(activation));
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(jdbc.sql("SELECT status FROM telegram_bot_delivery WHERE event_id = ?")
                        .param(activation.eventId()).query(String.class).list()).containsExactly("REVIEW"));
        verify(api, times(1)).sendMessage(eq(-1009001L), any(TelegramText.class));
    }
}
