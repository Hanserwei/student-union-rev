package com.studentunion.telegrambot.notification;

import java.math.BigInteger;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.support.NoOpTaskScheduler;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;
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

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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

    private static IncentiveStatsSnapshot rankings(long unsettledDays) {
        return new IncentiveStatsSnapshot(0, BigInteger.ZERO, BigInteger.ZERO, 0, 0, unsettledDays, null);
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
}
