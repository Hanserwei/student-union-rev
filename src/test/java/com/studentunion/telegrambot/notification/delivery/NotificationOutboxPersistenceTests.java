package com.studentunion.telegrambot.notification.delivery;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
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
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@ActiveProfiles("test")
@SpringBootTest(properties = {"app.telegram-bot.enabled=true", "app.telegram-bot.bot-token=test",
        "app.telegram-bot.notifications.broadcast-channel-id=-505"})
@Import(NoOpTaskScheduler.class)
@DisplayName("通知队列的认领代次与竞拍播报资格")
class NotificationOutboxPersistenceTests {
    private static final Instant NOW = Instant.parse("2026-10-12T00:00:00Z");
    private static final TelegramText CARD = new TelegramText("上架提醒", null, null);

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    private final AuctionActivatedEvent event = new AuctionActivatedEvent(UUID.randomUUID(), UUID.randomUUID(),
            "场次", 200, NOW, NOW.minusSeconds(300));
    @Autowired
    JdbcClient jdbc;
    @Autowired
    TransactionTemplate transactions;
    @Autowired
    NotificationOutbox outbox;
    @Autowired
    NotificationWorker worker;
    @MockitoBean
    TelegramApiClient api;
    @MockitoBean
    Clock clock;

    @BeforeEach
    void prepare() {
        when(clock.instant()).thenReturn(NOW);
    }

    @Test
    @DisplayName("两连接竞争同一到期任务时只有一个工作线程能领取")
    void oneClaim() throws Exception {
        enqueue();
        var start = new CyclicBarrier(2);
        Callable<Optional<PendingDelivery>> claim = () -> {
            start.await(5, TimeUnit.SECONDS);
            return outbox.claim();
        };

        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Optional<PendingDelivery>>> results = pool.invokeAll(List.of(claim, claim));
            assertThat(List.of(results.getFirst().get(), results.getLast().get()))
                    .filteredOn(Optional::isPresent).hasSize(1);
        }
        assertThat(status()).isEqualTo("SENDING");
    }

    @Test
    @DisplayName("反复本地延期不耗远端预算，同次数旧确认无法覆盖新认领")
    void rejectsStaleClaim() {
        enqueue();
        for (int i = 1; i <= 9; i++) {
            PendingDelivery item = outbox.claim().orElseThrow();
            assertThat(item.attempts()).isOne();
            outbox.defer(item, Duration.ofSeconds(1));
            assertThat(outbox.claim()).isEmpty();
            when(clock.instant()).thenReturn(NOW.plusSeconds(i));
        }
        PendingDelivery last = outbox.claim().orElseThrow();
        outbox.defer(last, Duration.ZERO);
        PendingDelivery current = outbox.claim().orElseThrow();

        outbox.finish(last, "SENT", Duration.ZERO);

        assertThat(current.claimId()).isNotEqualTo(last.claimId());
        assertThat(status()).isEqualTo("SENDING");
        outbox.finish(current, "SENT", Duration.ZERO);
        assertThat(status()).isEqualTo("SENT");
    }

    @ParameterizedTest
    @ValueSource(strings = {"SETTLED", "ACTIVE"})
    @DisplayName("实际到期或已经交割后才重投上架事件，均跳过播报")
    void skipsLateActivation(String state) {
        auction(state, 0);
        enqueue();

        assertSkipped();
    }

    @Test
    @DisplayName("排队时仍在延时窗口，实际到期前取消场次也必须跳过播报")
    void skipsCancelledAuctionBeforeDeadline() {
        auction("ACTIVE", 30);
        enqueue();
        jdbc.sql("UPDATE auction_session SET status = 'CANCELLED' WHERE id = ?").param(event.auctionId()).update();

        assertSkipped();
    }

    @Test
    @DisplayName("场次已删除时无法确认上架状态，跳过播报")
    void skipsMissingAuction() {
        enqueue();

        assertSkipped();
    }

    @Test
    @DisplayName("旧任务没有场次标识时不能仅凭频道匹配发送")
    void skipsUnverifiableLegacyTask() {
        auction("ACTIVE", 30);
        enqueue();
        jdbc.sql("UPDATE telegram_bot_delivery SET auction_id = NULL WHERE event_id = ?")
                .param(event.eventId()).update();

        assertSkipped();
    }

    @Test
    @DisplayName("上架时预计截止点已过但场次仍在延时窗口内，允许播报")
    void respectsExtension() {
        auction("ACTIVE", 30);
        enqueue();

        worker.drain();

        verify(api).sendMessage(-505, CARD);
        assertThat(status()).isEqualTo("SENT");
    }

    private void enqueue() {
        transactions.executeWithoutResult(_ -> {
            assertThat(outbox.begin(event)).isTrue();
            outbox.enqueue(event, -505, CARD);
        });
    }

    private void assertSkipped() {
        worker.drain();

        verify(api, never()).sendMessage(-505, CARD);
        assertThat(status()).isEqualTo("SKIPPED");
        assertThat(jdbc.sql("SELECT attempts FROM telegram_bot_delivery WHERE event_id = ?")
                .param(event.eventId()).query(Integer.class).single()).isZero();
    }

    private void auction(String state, int extension) {
        jdbc.sql("""
                INSERT INTO auction_session (id, title, item_description, rules_text, notice_text, starts_at,
                    scheduled_ends_at, effective_ends_at, total_extended_seconds, status, settled_at)
                VALUES (?, '场次', '', '', '', ?, ?, ?, ?, ?, ?)
                """).params(event.auctionId(), Timestamp.from(NOW.minusSeconds(300)), Timestamp.from(NOW),
                Timestamp.from(NOW.plusSeconds(extension)), extension, state,
                "SETTLED".equals(state) ? Timestamp.from(NOW) : null).update();
    }

    private String status() {
        return jdbc.sql("SELECT status FROM telegram_bot_delivery WHERE event_id = ?")
                .param(event.eventId()).query(String.class).single();
    }
}
