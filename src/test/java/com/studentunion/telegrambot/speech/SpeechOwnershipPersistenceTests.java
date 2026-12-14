package com.studentunion.telegrambot.speech;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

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
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.incentive.api.SpeechIntake;
import com.studentunion.incentive.api.SpeechSyncResult;
import com.studentunion.incentive.application.ranking.RankingAdminService;
import com.studentunion.incentive.application.ranking.SpeechRankingService;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.telegrambot.security.BotSecurityContextRunner;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@ActiveProfiles("test")
@Import(NoOpTaskScheduler.class)
@SpringBootTest(properties = {"app.telegram-bot.enabled=true", "app.telegram-bot.bot-token=test",
        "app.telegram-bot.speech.enabled=true", "app.telegram-bot.speech.group-ids=-101"})
@DisplayName("换绑后的发言归属、关账与奖励")
class SpeechOwnershipPersistenceTests {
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
    RankingAdminService manual;
    @Autowired
    BotSecurityContextRunner security;
    @Autowired
    BotSpeechCounterRepository counters;
    @Autowired
    SpeechIntake intake;

    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    @DisplayName("原会员另绑后，无论是否新增发言，旧来源只给结算时绑定的会员发奖")
    void movesEvenWithoutNewMessages(int extra) {
        LocalDate day = LocalDate.of(2020, 1, 1 + extra);
        long source = 1000 + extra;
        UUID first = member(source);
        Instant time = noon(day);
        counters.collect(new GroupSpeechMessage(-101, 201 + extra * 10, source, time));
        sync.sync();
        assertThat(owner(day, source)).isEqualTo(first);

        rebind(first, 2000 + extra);
        UUID second = member(source);
        if (extra > 0) {
            counters.collect(new GroupSpeechMessage(-101, 202 + extra * 10, source, time.minusSeconds(1)));
            sync.sync();
            assertThat(owner(day, source)).isEqualTo(second);
        }
        assertThat(ranking.settleDailyRanking(day)).isTrue();

        assertThat(owner(day, source)).isEqualTo(second);
        assertThat(winners(day)).containsExactly(second);
        assertThat(score(day, second)).isEqualTo(1 + extra);
        assertThat(rewards(day)).containsExactly(second);

        rebind(second, 3000 + extra);
        rebind(first, source);
        assertThat(ranking.settleDailyRanking(day)).isFalse();
        assertThat(winners(day)).containsExactly(second);
        assertThat(rewards(day)).containsExactly(second);
    }

    @Test
    @DisplayName("旧快照延迟到换绑后才提交时，仍迁移同来源的最高累计数")
    void staleDeliveryAfterRebinding() {
        LocalDate day = LocalDate.of(2020, 1, 3);
        UUID first = member(1010);
        counters.collect(new GroupSpeechMessage(-101, 203, 1010, noon(day)));
        counters.collect(new GroupSpeechMessage(-101, 204, 1010, noon(day).minusSeconds(2)));
        sync.sync();
        rebind(first, 2010);
        UUID second = member(1010);

        assertThat(intake.syncSpeechSample(1010, day, 1, noon(day).minusSeconds(3)))
                .isEqualTo(SpeechSyncResult.APPLIED);

        assertThat(owner(day, 1010)).isEqualTo(second);
        assertThat(score(day, second)).isEqualTo(2);
    }

    @Test
    @DisplayName("曾经确认的来源变为未绑定时，不给另绑的原会员发奖")
    void removesUnboundSource() {
        LocalDate day = LocalDate.of(2020, 1, 4);
        UUID first = member(1020);
        counters.collect(new GroupSpeechMessage(-101, 205, 1020, noon(day)));
        sync.sync();
        rebind(first, 2020);

        ranking.settleDailyRanking(day);

        assertThat(winners(day)).isEmpty();
        assertThat(rewards(day)).isEmpty();
    }

    @Test
    @DisplayName("换绑双方更晚或同刻的人工快照保留，来源迁移不能改写任一人的人工计数")
    void preservesManualOverrides() {
        LocalDate day = LocalDate.of(2020, 1, 5);
        Instant time = noon(day);
        UUID first = member(1030);
        counters.collect(new GroupSpeechMessage(-101, 206, 1030, time));
        sync.sync();
        ranking.syncHourly(day, first, 40, time.plusSeconds(1));
        rebind(first, 2030);
        UUID second = member(1030);
        ranking.syncHourly(day, second, 20, time);

        ranking.settleDailyRanking(day);

        assertThat(winners(day)).containsExactly(first, second);
        assertThat(score(day, first)).isEqualTo(40);
        assertThat(score(day, second)).isEqualTo(20);
        assertThat(jdbc.sql("SELECT count(*) FROM speech_daily_stat WHERE stat_date = ? AND counter_source IS NULL")
                .param(day).query(Integer.class).single()).isEqualTo(2);
    }

    @Test
    @DisplayName("跨过五百个来源换绑时，首尾互换的旧读数不阻挡各自当前来源")
    void swapsAcrossPages() {
        LocalDate day = LocalDate.of(2020, 1, 6);
        UUID first = member(4000);
        UUID last = member(4500);
        jdbc.sql("""
                INSERT INTO telegram_bot_speech_counter (stat_date, telegram_user_id, message_count, last_message_at)
                SELECT ?, n, n - 3999, (?::date + n * INTERVAL '1 second') AT TIME ZONE 'UTC'
                FROM generate_series(4000, 4500) n
                """).params(day, day).update();
        intake.syncSpeechSample(4000, day, 1, noon(day));
        intake.syncSpeechSample(4500, day, 501, noon(day));
        rebind(first, 5000);
        rebind(last, 4000);
        rebind(first, 4500);

        ranking.settleDailyRanking(day);

        assertThat(winners(day)).containsExactly(first, last);
        assertThat(score(day, first)).isEqualTo(501);
        assertThat(score(day, last)).isOne();
        assertThat(jdbc.sql("""
                SELECT count(*) FROM telegram_bot_speech_counter WHERE stat_date = ? AND finalized_at IS NOT NULL
                """).param(day).query(Integer.class).single()).isEqualTo(501);
    }

    @Test
    @DisplayName("末条接收尚未提交时，人工补结和自动日结均须等待，提交后只冻结和奖励一次")
    void overlappingSettlementsWaitForLastReceipt() throws Exception {
        LocalDate day = LocalDate.of(2020, 1, 7);
        UUID first = member(1040);
        counters.collect(new GroupSpeechMessage(-101, 207, 1040, noon(day)));
        sync.sync();
        rebind(first, 2040);
        UUID second = member(1040);

        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> waiting = transactions.execute(_ -> {
                counters.collect(new GroupSpeechMessage(-101, 817, 1040, noon(day).minusSeconds(1)));
                Future<?> admin = pool.submit(() -> security.run(operator(), () -> manual.settle(day, "核对发言")));
                Future<?> automatic = pool.submit(() -> ranking.settleDailyRanking(day));
                await().pollInSameThread().until(() -> jdbc.sql("""
                        SELECT count(*) FROM pg_locks WHERE locktype = 'advisory' AND NOT granted
                          AND pg_backend_pid() = ANY(pg_blocking_pids(pid))
                        """).query(Integer.class).single() == 2);
                return List.of(admin, automatic);
            });
            for (Future<?> attempt : waiting) {
                attempt.get(10, TimeUnit.SECONDS);
            }
        }

        assertThat(winners(day)).containsExactly(second);
        assertThat(score(day, second)).isEqualTo(2);
        assertThat(rewards(day)).containsExactly(second);
    }

    @Test
    @DisplayName("小时同步持有日期共享锁时日结等待，提交后归档、冻结和奖励均只有一份")
    void settlementWaitsForSync() throws Exception {
        LocalDate day = LocalDate.of(2020, 1, 8);
        UUID user = member(1050);
        counters.collect(new GroupSpeechMessage(-101, 818, 1050, noon(day)));

        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<Boolean> settlement = transactions.execute(_ -> {
                assertThat(intake.syncSpeechSample(1050, day, 1, noon(day))).isEqualTo(SpeechSyncResult.APPLIED);
                Future<Boolean> waiting = pool.submit(() -> ranking.settleDailyRanking(day));
                await().pollInSameThread().until(() -> jdbc.sql("""
                        SELECT EXISTS (SELECT 1 FROM pg_locks WHERE locktype = 'advisory' AND NOT granted
                            AND pg_backend_pid() = ANY(pg_blocking_pids(pid)))
                        """).query(Boolean.class).single());
                return waiting;
            });
            assertThat(settlement.get(10, TimeUnit.SECONDS)).isTrue();
        }

        assertThat(intake.syncSpeechSample(1050, day, 2, noon(day))).isEqualTo(SpeechSyncResult.CLOSED);
        assertThat(winners(day)).containsExactly(user);
        assertThat(rewards(day)).containsExactly(user);
        assertThat(jdbc.sql("""
                SELECT synced_count FROM telegram_bot_speech_counter WHERE stat_date = ? AND finalized_at IS NOT NULL
                """).param(day).query(Integer.class).single()).isOne();
    }

    private static Instant noon(LocalDate day) {
        return day.atTime(12, 0).toInstant(ZoneOffset.UTC);
    }

    private static TelegramOperator operator() {
        UUID id = UUID.randomUUID();
        var actor = new CurrentUser(id.toString(), Set.of(ActorRole.ADMIN));
        return new TelegramOperator(id, "admin", "管理员", actor, 818);
    }

    private UUID member(long telegramId) {
        UUID user = UUID.randomUUID();
        String username = user.toString().replace("-", "");
        jdbc.sql("""
                INSERT INTO user_account (id, username, display_name, invite_code, status)
                VALUES (?, ?, '会员', ?, 'ACTIVE')
                """).params(user, username, username.toUpperCase(Locale.ROOT)).update();
        jdbc.sql("""
                INSERT INTO external_identity
                    (id, user_id, provider, external_user_id, external_display_name, verified_at)
                VALUES (?, ?, 'TELEGRAM', ?, '会员', now())
                """).params(UUID.randomUUID(), user, Long.toString(telegramId)).update();
        return user;
    }

    private void rebind(UUID user, long telegramId) {
        jdbc.sql("UPDATE external_identity SET external_user_id = ? WHERE user_id = ?")
                .params(Long.toString(telegramId), user).update();
    }

    private UUID owner(LocalDate day, long source) {
        return jdbc.sql("SELECT user_id FROM speech_daily_stat WHERE stat_date = ? AND counter_source = ?")
                .params(day, source).query(UUID.class).single();
    }

    private int score(LocalDate day, UUID user) {
        return jdbc.sql("SELECT message_count FROM speech_daily_stat WHERE stat_date = ? AND user_id = ?")
                .params(day, user).query(Integer.class).single();
    }

    private List<UUID> winners(LocalDate day) {
        return jdbc.sql("SELECT user_id FROM speech_daily_ranking WHERE stat_date = ? ORDER BY rank_position")
                .param(day).query(UUID.class).list();
    }

    private List<UUID> rewards(LocalDate day) {
        return jdbc.sql("SELECT user_id FROM points_ledger WHERE idempotency_key LIKE ?")
                .param("speech-rank:" + day + ":%").query(UUID.class).list();
    }
}
