package com.studentunion.telegrambot.state;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.node.JsonNodeFactory;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.shared.error.ConflictException;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static com.studentunion.telegrambot.testsupport.BotTestOperators.operator;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("Telegram Bot V21 迁移与五类状态的 PostgreSQL 原子读写")
class TelegramBotPersistenceTests {
    private static final Instant MIDNIGHT = Instant.parse("2026-05-01T00:00:00Z");

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    JdbcClient jdbc;
    @Autowired
    BotCallbackStore callbacks;
    @Autowired
    BotConversationStore conversations;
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
    @DisplayName("V21 在新库成功执行一次，发言表只保留计数、统计日、用户标识与同步进度")
    void migratesBotTables() {
        assertThat(jdbc.sql("""
                SELECT script FROM flyway_schema_history WHERE version = '21' AND success
                """).query(String.class).list()).containsExactly("V21__init_telegram_bot_state.sql");
        assertThat(jdbc.sql("""
                SELECT table_name FROM information_schema.tables
                WHERE table_schema = current_schema() AND starts_with(table_name, 'telegram_bot_')
                """).query(String.class).list()).containsExactlyInAnyOrder(
                "telegram_bot_speech_counter", "telegram_bot_callback_action", "telegram_bot_conversation",
                "telegram_bot_alert_state", "telegram_bot_polling_cursor");
        assertThat(jdbc.sql("""
                SELECT column_name FROM information_schema.columns
                WHERE table_schema = current_schema() AND table_name = 'telegram_bot_speech_counter'
                """).query(String.class).list()).containsExactlyInAnyOrder(
                "stat_date", "telegram_user_id", "message_count", "last_message_at", "synced_count", "synced_at");
    }

    @Test
    @DisplayName("同一调账业务键并发签发仅一方成功，消费后仍不能重复签发")
    void claimsAdjustmentKey() throws Exception {
        TelegramOperator owner = operator(51);
        var action = new BotCallbackAction("incentive.adjust.confirm",
                JsonNodeFactory.instance.objectNode().put("amount", 10), null, "tg-adjust:test");
        Callable<Optional<String>> issue = () -> {
            try {
                return Optional.of(callbacks.issue(owner, action));
            } catch (ConflictException duplicate) {
                return Optional.empty();
            }
        };

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Optional<String>>> attempts = pool.invokeAll(List.of(issue, issue));
            List<String> tokens = Stream.of(attempts.getFirst().get(), attempts.getLast().get())
                    .flatMap(Optional::stream).toList();

            assertThat(tokens).hasSize(1);
            String token = tokens.getFirst().substring(BotCallbackStore.PREFIX.length());
            assertThat(callbacks.consume(owner, token)).contains(action);
            assertThat(callbacks.consume(owner, token)).isEmpty();
            assertThat(issue.call()).isEmpty();
        }
    }

    @Test
    @DisplayName("同一 Telegram 用户重新绑定后，旧操作者不能读取或清除新账号的步骤")
    void isolatesReboundConversations() {
        TelegramOperator original = operator(52);
        TelegramOperator rebound = operator(52);
        var reason = new BotConversation("ops.reason", JsonNodeFactory.instance.objectNode().put("token", "one"));
        var next = new BotConversation("auction.reason",
                JsonNodeFactory.instance.objectNode().put("expectedVersion", 7));
        conversations.save(original, reason);
        conversations.save(rebound, next);

        conversations.clear(original);

        assertThat(conversations.findActive(original)).isEmpty();
        assertThat(conversations.findActive(rebound)).contains(next);
        conversations.clear(rebound);
        assertThat(conversations.findActive(rebound)).isEmpty();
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
    @DisplayName("多个巡检实例同时观察到同一故障时只有一次告警资格")
    void claimsIncidentOnce() throws Exception {
        var alert = new BotAlert("concurrent", "failure");
        Callable<Boolean> claim = () -> alerts.claim(alert);

        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<Boolean>> results = pool.invokeAll(List.of(claim, claim));

            assertThat(List.of(results.getFirst().get(), results.getLast().get()))
                    .containsExactlyInAnyOrder(true, false);
        }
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
    void advancesMonotonically() throws Exception {
        try (ExecutorService pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> newer = pool.submit(() -> cursors.advance("one", 42));
            Future<?> older = pool.submit(() -> cursors.advance("one", 41));
            newer.get();
            older.get();
        }
        cursors.advance("one", 3);

        assertThat(cursors.nextOffset("one")).isEqualTo(43);
        assertThat(cursors.nextOffset("two")).isZero();
    }
}
