package com.studentunion.telegrambot.notification.delivery;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.support.NoOpTaskScheduler;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.auction.AuctionActivatedEvent;
import com.studentunion.content.application.admin.AnnouncementEditor;
import com.studentunion.content.application.admin.draft.AnnouncementDraft;
import com.studentunion.content.application.admin.view.ContentRevision;
import com.studentunion.content.domain.announcement.AnnouncementCategory;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.security.WithActor;
import com.studentunion.telegrambot.client.InlineKeyboardButton;
import com.studentunion.telegrambot.client.InlineKeyboardMarkup;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@ActiveProfiles("test")
@SpringBootTest(properties = {"app.telegram-bot.enabled=true", "app.telegram-bot.bot-token=test",
        "app.telegram-bot.notifications.broadcast-channel-id=-1001234"})
@Import(NoOpTaskScheduler.class)
@WithActor(ActorRole.ADMIN)
@DisplayName("公告预约播报与实际撤稿")
class AnnouncementDeliveryPersistenceTests {
    private static final Instant NOW = Instant.parse("2026-07-01T00:00:00Z");
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    AnnouncementEditor cms;
    @Autowired
    JdbcClient jdbc;
    @Autowired
    NotificationWorker worker;
    @Autowired
    NotificationOutbox outbox;
    @Autowired
    TransactionTemplate transactions;
    @MockitoBean
    Clock clock;
    @MockitoBean
    TelegramApiClient api;

    @BeforeEach
    void start() {
        when(clock.instant()).thenReturn(NOW);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
    }

    @Test
    @DisplayName("已下架的预约稿件到点不发送，任务终态可核对")
    void withdrawsBeforeDeadline() {
        ContentRevision published = scheduled();
        cms.unpublish(published.id(), null, published.version());
        when(clock.instant()).thenReturn(NOW.plusSeconds(60));

        worker.drain();

        verify(api, never()).sendMessage(eq(-1001234L), any(TelegramText.class));
        assertThat(jdbc.sql("SELECT status FROM telegram_bot_delivery WHERE announcement_id = ?")
                .param(published.id()).query(String.class).single()).isEqualTo("SKIPPED");
    }

    @Test
    @DisplayName("改期后只发送新发布批次，调整置顶不取消新预约")
    void reschedules() {
        ContentRevision published = scheduled();
        ContentRevision changed = cms.publish(published.id(), null, published.version(), NOW.plusSeconds(120));
        cms.repin(changed.id(), null, changed.version(), true, null);
        awaitCount(published, 2);

        when(clock.instant()).thenReturn(NOW.plusSeconds(60));
        worker.drain();
        verify(api, never()).sendMessage(eq(-1001234L), any(TelegramText.class));
        when(clock.instant()).thenReturn(NOW.plusSeconds(120));
        worker.drain();
        worker.drain();

        verify(api).sendMessage(eq(-1001234L), any(TelegramText.class));
    }

    @Test
    @DisplayName("事务回滚允许重新登记，重复事件不重建已登记的目标")
    void registersExactlyOnce() {
        var event = new AuctionActivatedEvent(UUID.randomUUID(), UUID.randomUUID(), "测试场", 100, NOW.plusSeconds(10),
                NOW);
        var button = new InlineKeyboardButton("管理台", null, "https://console.example.org");
        var card = new TelegramText("交割摘要", null, new InlineKeyboardMarkup(List.of(List.of(button))));
        transactions.executeWithoutResult(status -> {
            assertThat(outbox.begin(event)).isTrue();
            outbox.enqueue(event, 903, card);
            status.setRollbackOnly();
        });

        transactions.executeWithoutResult(_ -> {
            assertThat(outbox.begin(event)).isTrue();
            outbox.enqueue(event, 903, card);
        });
        transactions.executeWithoutResult(_ -> assertThat(outbox.begin(event)).isFalse());

        PendingDelivery queued = outbox.claim().orElseThrow();
        assertThat(queued.card()).isEqualTo(card);
        outbox.finish(queued, "SENT", Duration.ZERO);
        assertThat(outbox.claim()).isEmpty();
    }

    private ContentRevision scheduled() {
        ContentRevision draft = cms.create(new AnnouncementDraft(null, AnnouncementCategory.OFFICIAL,
                "预约稿件", "摘要", "正文", null, null, "编辑", null, List.of(), List.of(), List.of(), false, 0, null));
        ContentRevision published = cms.publish(draft.id(), null, draft.version(), NOW.plusSeconds(60));
        awaitCount(published, 1);
        return published;
    }

    private void awaitCount(ContentRevision published, int count) {
        await().untilAsserted(
                () -> assertThat(jdbc.sql("SELECT count(*) FROM telegram_bot_delivery WHERE announcement_id = ?")
                        .param(published.id()).query(Integer.class).single()).isEqualTo(count));
    }
}
