package com.studentunion.telegrambot.state;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Telegram 发言增量、告警和游标的原子更新")
class BotOperationalStatePersistenceTests {
    private static final Instant MIDNIGHT = Instant.parse("2026-05-01T00:00:00Z");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    BotSpeechCounterStore counters;
    @Autowired
    BotAlertStateStore alerts;
    @Autowired
    BotPollingCursorStore cursors;
    @MockitoBean
    Clock clock;

    @BeforeEach
    void setClock() {
        when(clock.instant()).thenReturn(MIDNIGHT);
    }

    @Test
    @DisplayName("并发消息按 UTC 归日，旧快照确认不会漏掉后续发言或倒退同步进度")
    void countsAndAcknowledgesSnapshots() throws Exception {
        counters.increment(9, MIDNIGHT.minusSeconds(1));
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> tasks = IntStream.range(0, 20)
                    .<Future<?>>mapToObj(i -> pool.submit(() -> counters.increment(9, MIDNIGHT.plusSeconds(i))))
                    .toList();
            for (Future<?> task : tasks) {
                task.get();
            }
        }
        BotSpeechCounter yesterday = counters.pending(null, 1).getFirst();
        BotSpeechCounter snapshot = counters.pending(yesterday, 1).getFirst();
        assertThat(yesterday.statDate()).isEqualTo(LocalDate.parse("2026-04-30"));
        assertThat(snapshot).isEqualTo(new BotSpeechCounter(LocalDate.parse("2026-05-01"),
                9, 20, MIDNIGHT.plusSeconds(19), 0));

        counters.increment(9, MIDNIGHT);
        counters.markSynced(yesterday);
        counters.markSynced(snapshot);

        BotSpeechCounter next = counters.pending(null, 1).getFirst();
        assertThat(next.messageCount()).isEqualTo(21);
        assertThat(next.syncedCount()).isEqualTo(20);
        counters.markSynced(next);
        counters.markSynced(snapshot);
        assertThat(counters.pending(null, 1)).isEmpty();
    }

    @Test
    @DisplayName("相同故障只在冷却到期时再通知，指纹变化与恢复后复发立即放行")
    void deduplicatesNotifications() {
        var first = new BotAlert("queue", "slow");
        var changed = new BotAlert("queue", "stopped");

        assertThat(alerts.claim(first)).isTrue();
        assertThat(alerts.claim(first)).isFalse();
        when(clock.instant()).thenReturn(MIDNIGHT.plusSeconds(1800));
        assertThat(alerts.claim(first)).isTrue();
        assertThat(alerts.claim(changed)).isTrue();
        assertThat(alerts.resolve(first)).isFalse();
        assertThat(alerts.findActive(first.key())).contains(changed);
        assertThat(alerts.resolve(changed)).isTrue();
        assertThat(alerts.findActive(changed.key())).isEmpty();
        assertThat(alerts.resolve(changed)).isFalse();
        assertThat(alerts.claim(changed)).isTrue();
    }

    @Test
    @DisplayName("不同机器人游标隔离，旧确认不能覆盖新断点")
    void advancesMonotonically() {
        cursors.advance("one", 42);
        cursors.advance("one", 3);

        assertThat(cursors.nextOffset("one")).isEqualTo(43);
        assertThat(cursors.nextOffset("two")).isZero();
    }
}
