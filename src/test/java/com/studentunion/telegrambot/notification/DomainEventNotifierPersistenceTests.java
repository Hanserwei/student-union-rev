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
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

import com.studentunion.auction.AuctionSettledEvent;
import com.studentunion.report.ReportSubmittedEvent;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CityCode;
import com.studentunion.shared.security.WithActor;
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
    @Autowired
    JsonMapper json;
    @MockitoBean
    TelegramApiClient api;

    @Test
    @DisplayName("提交后登记投递，重投同一事件只发送一次，未知远端结果保留待核对状态")
    void completesDespiteTelegramFailure() {
        Instant now = Instant.now();
        var event = new AuctionSettledEvent(UUID.randomUUID(), UUID.randomUUID(), "测试场", 150, now);
        doThrow(new IllegalStateException()).when(api).sendMessage(eq(-1009001L), any(TelegramText.class));

        transaction.executeWithoutResult(_ -> publisher.publishEvent(event));
        awaitCompleted(event.eventId(), "telegrambot.auction-settled", 1);
        transaction.executeWithoutResult(_ -> publisher.publishEvent(event));
        awaitCompleted(event.eventId(), "telegrambot.auction-settled", 2);

        assertThat(jdbc.sql("SELECT count(*) FROM telegram_bot_notified_event WHERE event_id = ?")
                .param(event.eventId()).query(Integer.class).single()).isOne();
        await().atMost(Duration.ofSeconds(10))
                .untilAsserted(() -> assertThat(jdbc.sql("SELECT status FROM telegram_bot_delivery WHERE event_id = ?")
                        .param(event.eventId()).query(String.class).list()).containsExactly("REVIEW"));
        verify(api, times(1)).sendMessage(eq(-1009001L), any(TelegramText.class));
    }

    @Test
    @WithActor(ActorRole.ADMIN)
    @DisplayName("旧投稿载荷携带匿名和游客标志时仍可重投，新事件不再持久化这些标志")
    void replaysOldSubmission() {
        var event = new ReportSubmittedEvent(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                new CityCode("cd"), "A1", 0, Instant.now());
        ObjectNode payload = json.valueToTree(event);
        assertThat(payload.has("anonymous") || payload.has("guestSubmission")).isFalse();
        payload.put("anonymous", true).put("guestSubmission", true);

        replay(event.getClass(), "telegrambot.report-submitted", payload);

        awaitCompleted(event.eventId(), "telegrambot.report-submitted", 1);
        assertThat(jdbc.sql("SELECT count(*) FROM telegram_bot_notified_event WHERE event_id = ?")
                .param(event.eventId()).query(Integer.class).single()).isOne();
    }

    @Test
    @WithActor(ActorRole.ADMIN)
    @DisplayName("旧交割载荷的中标人字段被忽略，两次不同发布重投只生成一张无身份的频道卡")
    void replaysOldSettlement() {
        var event = new AuctionSettledEvent(UUID.randomUUID(), UUID.randomUUID(), "旧场次", 620, Instant.now());
        ObjectNode payload = json.valueToTree(event);
        assertThat(payload.has("winnerUserId")).isFalse();
        payload.put("winnerUserId", UUID.randomUUID().toString());

        replay(event.getClass(), "telegrambot.auction-settled", payload);
        awaitCompleted(event.eventId(), "telegrambot.auction-settled", 1);
        replay(event.getClass(), "telegrambot.auction-settled", payload);
        awaitCompleted(event.eventId(), "telegrambot.auction-settled", 2);

        await().untilAsserted(() -> assertThat(jdbc.sql("""
                SELECT card ->> 'text' FROM telegram_bot_delivery WHERE event_id = ? AND status = 'SENT'
                """).param(event.eventId()).query(String.class).list())
                .containsExactly("竞拍已结束 · 旧场次\n成交 620 积分"));
    }

    private void replay(Class<?> type, String listener, ObjectNode payload) {
        UUID id = UUID.randomUUID();
        jdbc.sql("""
                INSERT INTO event_publication (id, listener_id, event_type, serialized_event, publication_date,
                    status, completion_attempts)
                VALUES (?, ?, ?, ?, now() - interval '1 hour', 'FAILED', 1)
                """).params(id, listener, type.getName(), json.writeValueAsString(payload)).update();
        events.resubmit(id, "核对旧版通知");
    }

    private void awaitCompleted(UUID event, String listener, int count) {
        await().atMost(Duration.ofSeconds(10)).untilAsserted(() -> assertThat(jdbc.sql("""
                SELECT id FROM event_publication WHERE listener_id = ? AND status = 'COMPLETED'
                    AND serialized_event::jsonb ->> 'eventId' = ?
                """).params(listener, event.toString()).query(UUID.class).list()).hasSize(count)
                .doesNotHaveDuplicates());
    }
}
