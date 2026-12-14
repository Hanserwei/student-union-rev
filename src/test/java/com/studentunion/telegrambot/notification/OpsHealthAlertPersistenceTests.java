package com.studentunion.telegrambot.notification;

import java.math.BigInteger;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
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
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import com.studentunion.identity.TelegramOperator;
import com.studentunion.identity.TelegramOperatorLookup;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.api.IncentiveStatsSnapshot;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.telegrambot.client.TelegramApiClient;
import com.studentunion.telegrambot.client.TelegramText;
import com.studentunion.telegrambot.notification.alert.BotAlert;
import com.studentunion.telegrambot.notification.alert.BotAlertClaim;
import com.studentunion.telegrambot.notification.alert.BotAlertState;
import com.studentunion.telegrambot.notification.alert.BotAlertStateRepository;
import com.studentunion.telegrambot.security.BotSecurityContextRunner;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@ActiveProfiles("test")
@SpringBootTest(properties = {"app.telegram-bot.enabled=true", "app.telegram-bot.bot-token=test",
        "app.telegram-bot.health-alerts.enabled=true",
        "app.telegram-bot.health-alerts.cooldown=90s"})
// 由测试时钟驱动每次巡检，避免启动时的首次自动检查在独立事务中抢先领取通知资格。
@Import(NoOpTaskScheduler.class)
@Transactional
@DisplayName("运维巡检的实际凭证统计授权与 PostgreSQL 冷却状态")
class OpsHealthAlertPersistenceTests {
    private static final Instant NOW = Instant.parse("2026-05-01T12:00:00Z");
    private static final long ADMIN = 8001;

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);

    @Autowired
    OpsHealthAlertScheduler scheduler;
    @Autowired
    BotAlertStateRepository alerts;
    @Autowired
    OpsHealthReader reader;
    @Autowired
    BotNotificationSender sender;
    @Autowired
    TransactionTemplate transactions;
    @Autowired
    JdbcClient jdbc;
    @MockitoBean
    Clock clock;
    @MockitoBean
    TelegramOperatorLookup operators;
    @MockitoBean
    TelegramApiClient api;
    @MockitoBean
    IncentiveOpsPort incentives;

    @BeforeEach
    void configureAdmin() {
        UUID id = UUID.randomUUID();
        var actor = new CurrentUser(id.toString(), Set.of(ActorRole.ADMIN));
        when(clock.instant()).thenReturn(NOW);
        when(operators.activeAdminTelegramUserIds()).thenReturn(List.of(ADMIN));
        when(operators.findActiveOperator(ADMIN))
                .thenReturn(Optional.of(new TelegramOperator(id, "admin", "管理员", actor, ADMIN)));
    }

    @Test
    @DisplayName("相同日榜积压在配置的冷却边界前抑制，到达边界重新发送")
    void appliesConfiguredCooldown() {
        when(incentives.stats()).thenReturn(rankings(1));

        scheduler.check();
        when(clock.instant()).thenReturn(NOW.plusSeconds(89));
        scheduler.check();
        verify(api).sendMessage(eq(ADMIN), any(TelegramText.class));

        when(clock.instant()).thenReturn(NOW.plusSeconds(90));
        scheduler.check();
        verify(api, times(2)).sendMessage(eq(ADMIN), any(TelegramText.class));
    }

    @Test
    @DisplayName("冷却期内计数变化和恢复后同一指纹复发都应立即通知")
    void resetsAfterRecovery() {
        when(incentives.stats()).thenReturn(rankings(1), rankings(2), rankings(0), rankings(2));

        scheduler.check();
        scheduler.check();
        scheduler.check();
        verify(api, times(2)).sendMessage(eq(ADMIN), any(TelegramText.class));

        scheduler.check();
        verify(api, times(3)).sendMessage(eq(ADMIN), any(TelegramText.class));
    }

    @Test
    @DisplayName("全部失败不消耗正常冷却，下次巡检即可重试")
    void retriesWhenNobodyReceived() {
        when(incentives.stats()).thenReturn(rankings(1));
        doThrow(new IllegalStateException()).doReturn(null).when(api).sendMessage(eq(ADMIN), any(TelegramText.class));
        scheduler.check();

        when(clock.instant()).thenReturn(NOW.plusSeconds(60));
        scheduler.check();

        verify(api, times(2)).sendMessage(eq(ADMIN), any(TelegramText.class));
    }

    @Test
    @DisplayName("部分失败时只重试未送达的管理员")
    void retriesPartial() {
        when(operators.activeAdminTelegramUserIds()).thenReturn(List.of(ADMIN, 8002L));
        when(incentives.stats()).thenReturn(rankings(1));
        doThrow(new IllegalStateException()).doReturn(null).when(api).sendMessage(eq(8002L), any(TelegramText.class));
        scheduler.check();

        when(clock.instant()).thenReturn(NOW.plusSeconds(60));
        scheduler.check();

        verify(api).sendMessage(eq(ADMIN), any(TelegramText.class));
        verify(api, times(2)).sendMessage(eq(8002L), any(TelegramText.class));
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 2})
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    @DisplayName("慢实例提交旧异常时，不能覆盖新指纹的送达名单或刚完成的恢复")
    void discardsLateSample(int currentCount) throws Exception {
        var slow = new OpsHealthAlertScheduler(operators, new BotSecurityContextRunner(), reader, alerts, sender);
        var sampled = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        when(incentives.stats()).thenReturn(rankings(3));
        scheduler.check();
        doAnswer(_ -> {
            sampled.countDown();
            assertThat(release.await(10, TimeUnit.SECONDS)).isTrue();
            return rankings(1);
        }).doReturn(rankings(currentCount)).when(incentives).stats();

        // 慢实例保持独立的已提交读连接，让真实状态读取先于另一个实例的认领或恢复。
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Future<?> task = pool.submit(() -> transactions.executeWithoutResult(_ -> slow.check()));
            BotAlertState latest;
            try {
                assertThat(sampled.await(10, TimeUnit.SECONDS)).isTrue();
                scheduler.check();
                latest = alerts.snapshot("ops-health").orElseThrow();
            } finally {
                release.countDown();
            }
            task.get(10, TimeUnit.SECONDS);

            assertThat(alerts.snapshot("ops-health")).contains(latest);
            assertThat(latest.resolved()).isEqualTo(currentCount == 0);
            assertThat(jdbc
                    .sql("SELECT cardinality(delivered) FROM telegram_bot_alert_state WHERE alert_key = 'ops-health'")
                    .query(Integer.class).single()).isEqualTo(currentCount == 0 ? 0 : 1);
            verify(api, times(currentCount == 0 ? 1 : 2)).sendMessage(eq(ADMIN), any(TelegramText.class));
        } finally {
            jdbc.sql("DELETE FROM telegram_bot_alert_state WHERE alert_key = 'ops-health'").update();
        }
    }

    @Test
    @DisplayName("多个巡检实例同时观察到同一故障时只有一次告警资格")
    void claimsIncidentOnce() throws Exception {
        var alert = new BotAlert("concurrent", "failure");
        var bothObserved = new CyclicBarrier(2);
        Callable<Boolean> claim = () -> {
            Optional<BotAlertState> previous = alerts.snapshot(alert.key());
            bothObserved.await(5, TimeUnit.SECONDS);
            return alerts.claim(alert, previous).isPresent();
        };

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

        BotAlertClaim original = alerts.claim(first, alerts.snapshot(first.key())).orElseThrow();
        alerts.delivered(original, 901);
        alerts.complete(original, Duration.ZERO);
        assertThat(alerts.claim(first, alerts.snapshot(first.key()))).isEmpty();
        when(clock.instant()).thenReturn(NOW.plusSeconds(90));
        assertThat(alerts.claim(first, alerts.snapshot(first.key()))).isPresent();
        BotAlertClaim next = alerts.claim(changed, alerts.snapshot(changed.key())).orElseThrow();
        assertThat(alerts.resolve(new BotAlertState(first, original.generation(), false))).isFalse();
        var observed = new BotAlertState(changed, next.generation(), false);
        assertThat(alerts.snapshot(first.key())).contains(observed);
        assertThat(alerts.resolve(observed)).isTrue();
        BotAlertState recovered = alerts.snapshot(changed.key()).orElseThrow();
        assertThat(recovered.resolved()).isTrue();
        assertThat(recovered.generation()).isNotEqualTo(observed.generation());
        assertThat(alerts.resolve(observed)).isFalse();

        BotAlertClaim recurrence = alerts.claim(changed, alerts.snapshot(changed.key())).orElseThrow();
        assertThat(alerts.resolve(observed)).isFalse();
        assertThat(alerts.snapshot(changed.key())).contains(new BotAlertState(changed, recurrence.generation(), false));
    }

    private static IncentiveStatsSnapshot rankings(long unsettledDays) {
        return new IncentiveStatsSnapshot(0, BigInteger.ZERO, BigInteger.ZERO, 0, 0, unsettledDays, null);
    }
}
