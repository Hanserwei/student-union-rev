package com.studentunion.telegrambot.speech;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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

import com.studentunion.incentive.application.ranking.SpeechRankingService;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.telegrambot.client.TelegramChat;
import com.studentunion.telegrambot.client.TelegramMessage;
import com.studentunion.telegrambot.client.TelegramUser;
import com.studentunion.telegrambot.config.TelegramBotProperties;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@ActiveProfiles("test")
@Import(NoOpTaskScheduler.class)
@SpringBootTest(properties = {"app.telegram-bot.enabled=true", "app.telegram-bot.bot-token=test",
        "app.telegram-bot.speech.enabled=true", "app.telegram-bot.speech.group-ids=-101"})
@DisplayName("真实发言采集、激励同步与日榜入账")
class SpeechSettlementPersistenceTests {
    private static final Instant NOW = Instant.parse("2026-05-02T00:05:00Z");
    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    @Autowired
    JdbcClient jdbc;
    @Autowired
    TransactionTemplate transactions;
    @Autowired
    SpeechSyncScheduler sync;
    @Autowired
    SpeechRankingService ranking;
    @Autowired
    BotSpeechCounterRepository counters;
    @Autowired
    TelegramBotProperties settings;
    @MockitoBean
    Clock clock;

    @BeforeEach
    void init() {
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        when(clock.instant()).thenReturn(NOW);
    }

    @Test
    @DisplayName("日结早于小时同步时仍按昨日末笔发言入账，重跑不重复发放")
    void settlesLastSample() {
        UUID user = bind(991);
        counters.collect(new GroupSpeechMessage(-101, 101, 991, Instant.parse("2026-05-01T23:59:59.999999999Z")));
        LocalDate day = LocalDate.parse("2026-05-01");

        ranking.settleDailyRanking(day);
        sync.sync();
        ranking.settleDailyRanking(day);

        assertThat(count(user)).isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM points_ledger WHERE user_id = ?")
                .param(user).query(Integer.class).single()).isOne();
    }

    @Test
    @DisplayName("反序提交与同一微秒内的增量不能被旧采样时间吞掉")
    void countsLateCommits() {
        UUID user = bind(992);
        counters.collect(new GroupSpeechMessage(-101, 102, 992, NOW));
        sync.sync();

        counters.collect(new GroupSpeechMessage(-101, 103, 992, NOW.minusSeconds(1)));
        sync.sync();
        counters.collect(new GroupSpeechMessage(-101, 104, 992, NOW));
        sync.sync();

        assertThat(count(user)).isEqualTo(3);
    }

    @Test
    @DisplayName("两个采集实例交付同一条消息只计一次")
    void countsAcrossInstances() throws Exception {
        UUID user = bind(993);
        var message = new TelegramMessage(88, new TelegramChat(-101, "supergroup"),
                new TelegramUser(993, false, null), 100, "普通消息");

        var ready = new CountDownLatch(2);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> first = pool.submit(() -> collectTogether(message, ready));
            Future<?> second = pool.submit(() -> collectTogether(message, ready));
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }
        sync.sync();

        assertThat(count(user)).isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM telegram_bot_group_receipt WHERE chat_id = -101 AND message_id = 88")
                .query(Long.class).single()).isOne();
        assertThat(jdbc.sql("SELECT message_count FROM telegram_bot_speech_counter WHERE telegram_user_id = 993")
                .query(Integer.class).single()).isOne();
    }

    @Test
    @DisplayName("采集事务回滚后重投仍能计数，完成后跨 UTC 日期重投不再累计")
    void rollsBackReceiptWithCounter() {
        UUID user = bind(994);
        var first = new GroupSpeechMessage(-101, 89, 994, NOW);
        transactions.executeWithoutResult(status -> {
            counters.collect(first);
            status.setRollbackOnly();
        });

        counters.collect(first);
        counters.collect(new GroupSpeechMessage(-101, 89, 994, NOW.plusSeconds(86400)));
        sync.sync();

        assertThat(count(user)).isOne();
        assertThat(jdbc.sql("SELECT count(*) FROM telegram_bot_speech_counter WHERE telegram_user_id = 994")
                .query(Integer.class).single()).isOne();
    }

    @Test
    @DisplayName("手工采样晚于 Bot 采样时保持原数据，不误记同步进度")
    void preservesManualSnapshot() {
        UUID user = bind(995);
        ranking.syncHourly(LocalDate.of(2026, 5, 2), user, 40, NOW);
        counters.collect(new GroupSpeechMessage(-101, 105, 995, NOW.minusSeconds(3)));

        sync.sync();

        assertThat(count(user)).isEqualTo(40);
        assertThat(jdbc.sql("SELECT synced_count FROM telegram_bot_speech_counter WHERE telegram_user_id = 995")
                .query(Integer.class).single()).isZero();
    }

    @Test
    @DisplayName("日结事务回滚保留最后增量，重新结算后拒绝该日新计数")
    void rollbackAllowsSettlementRetry() {
        UUID user = bind(996);
        LocalDate day = LocalDate.parse("2026-04-28");
        Instant sent = day.atStartOfDay().toInstant(ZoneOffset.UTC);
        counters.collect(new GroupSpeechMessage(-101, 106, 996, sent));
        transactions.executeWithoutResult(status -> {
            ranking.settleDailyRanking(day);
            status.setRollbackOnly();
        });
        assertThat(jdbc.sql("SELECT synced_count FROM telegram_bot_speech_counter WHERE telegram_user_id = 996")
                .query(Integer.class).single()).isZero();

        assertThat(ranking.settleDailyRanking(day)).isTrue();
        assertThat(count(user)).isOne();
        assertThatThrownBy(() -> counters.collect(new GroupSpeechMessage(-101, 107, 996, sent)))
                .isInstanceOf(ConflictException.class);
    }

    /** 两个事务均已取得连接后再放行，确保收据唯一键存在真实竞争。 */
    private void collectTogether(TelegramMessage message, CountDownLatch ready) {
        transactions.executeWithoutResult(_ -> {
            ready.countDown();
            try {
                assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError(interrupted);
            }
            new GroupSpeechCollector(settings, counters, clock).onGroupMessage(message);
        });
    }

    private int count(UUID id) {
        return jdbc.sql("SELECT message_count FROM speech_daily_stat WHERE user_id = ?")
                .param(id).query(Integer.class).single();
    }

    private UUID bind(long telegram) {
        UUID id = UUID.randomUUID();
        String name = id.toString().replace("-", "");
        jdbc.sql("""
                INSERT INTO user_account(id, username, display_name, invite_code, status)
                VALUES (?, ?, '会员', ?, 'ACTIVE')
                """).params(id, name, name.toUpperCase(Locale.ROOT)).update();
        jdbc.sql("""
                INSERT INTO external_identity (id, user_id, provider, external_user_id,
                    external_display_name, verified_at)
                VALUES (?, ?, 'TELEGRAM', ?, '会员', now())
                """).params(UUID.randomUUID(), id, Long.toString(telegram)).update();
        return id;
    }
}
