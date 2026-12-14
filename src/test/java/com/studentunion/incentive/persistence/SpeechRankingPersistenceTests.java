package com.studentunion.incentive.persistence;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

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

import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.application.IncentiveAudit;
import com.studentunion.incentive.application.IncentiveSyncService;
import com.studentunion.incentive.application.ranking.RankingAdminService;
import com.studentunion.incentive.application.ranking.SpeechRankingQueryService;
import com.studentunion.incentive.application.ranking.SpeechRankingService;
import com.studentunion.incentive.application.ranking.view.AdminRankingDay;
import com.studentunion.incentive.application.ranking.view.DailyRankingView;
import com.studentunion.incentive.application.ranking.view.LeaderboardView;
import com.studentunion.incentive.application.ranking.view.RankingSettlement;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.security.WithActor;

import static com.studentunion.shared.jdbc.testsupport.PostgresTestImage.POSTGRES_IMAGE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@Testcontainers(disabledWithoutDocker = true)
@DirtiesContext
@SpringBootTest
@ActiveProfiles({"dev", "test"})
@DisplayName("发言统计、榜单及积分流水的一致性")
class SpeechRankingPersistenceTests {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer(POSTGRES_IMAGE);
    private static final Instant NOW = Instant.parse("2026-01-10T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 1, 10);
    @Autowired
    RankingAdminService admin;
    @Autowired
    IncentiveOpsPort operations;
    @Autowired
    SpeechRankingService ranking;
    @Autowired
    IncentiveSyncService sync;
    @Autowired
    SpeechRankingQueryService queries;
    @Autowired
    PointsAccountPort accounts;
    @Autowired
    JdbcClient jdbc;
    @MockitoBean
    Clock clock;

    @BeforeEach
    void resetCalendar() {
        when(clock.instant()).thenReturn(NOW);
        when(clock.getZone()).thenReturn(ZoneOffset.UTC);
        jdbc.sql("TRUNCATE speech_daily_stat, speech_daily_ranking, speech_settlement_day").update();
    }

    @Test
    @DisplayName("小时快照拒绝未绑定会员，乱序同步保留较新的累计值")
    void acceptsOnlyEligibleFreshCounts() {
        UUID member = member(true);
        UUID unbound = member(false);
        ranking.syncHourly(TODAY, member, 40, NOW);
        ranking.syncHourly(TODAY, member, 5, NOW.minusSeconds(3600));
        ranking.syncHourly(TODAY, unbound, 120, NOW);

        LeaderboardView board = queries.leaderboard(member);
        assertThat(board.telegramBound()).isTrue();
        assertThat(board.myRankPosition()).isOne();
        assertThat(board.entries()).singleElement().satisfies(entry -> {
            assertThat(entry.displayName()).isEqualTo("🌲***");
            assertThat(entry.messageCount()).isEqualTo(40);
        });
        assertThat(queries.leaderboard(unbound).telegramBound()).isFalse();
        assertThat(queries.leaderboard(unbound).myRankPosition()).isNull();
    }

    @Test
    @DisplayName("可信统计接受已绑定的外部标识并忽略未绑定访客")
    void resolvesTelegramIdentityForCollector() {
        UUID owner = member(true);
        long telegramId = jdbc.sql("SELECT external_user_id FROM external_identity WHERE user_id=?")
                .param(owner).query(Long.class).single();

        sync.speech(telegramId, TODAY, 9, NOW);
        sync.speech(Long.MAX_VALUE, TODAY, 99, NOW);

        assertThat(queries.weekly(owner).getFirst().messageCount()).isEqualTo(9);
        assertThat(jdbc.sql("SELECT count(*) FROM speech_daily_stat").query(Long.class).single()).isOne();
    }

    @Test
    @DisplayName("同步零条发言不会让会员获得当日名次或奖励")
    void skipsZeroCount() {
        UUID owner = member(true);
        LocalDate yesterday = TODAY.minusDays(1);
        ranking.syncHourly(yesterday, owner, 0, NOW.minusSeconds(86400));

        ranking.settleDailyRanking(yesterday);

        assertThat(queries.weekly(owner).get(1)).isEqualTo(new DailyRankingView(yesterday, null, 0, 0, "SETTLED"));
        assertThat(accounts.getStanding(owner).availablePoints()).isZero();
    }

    @Test
    @DisplayName("并发日结固化同分名次，迟到的同步和重新结算都不会改变奖励")
    void settlesTiesAndPaysExactlyOnce() throws Exception {
        LocalDate yesterday = TODAY.minusDays(1);
        List<UUID> users = List.of(member(true), member(true)).stream()
                .sorted(Comparator.comparing(UUID::toString)).toList();
        for (UUID user : users) {
            ranking.syncHourly(yesterday, user, 7, NOW.minusSeconds(86400));
        }
        UUID suspended = member(true);
        ranking.syncHourly(yesterday, suspended, 99, NOW.minusSeconds(86400));
        jdbc.sql("UPDATE user_account SET status='SUSPENDED' WHERE id=?").param(suspended).update();

        try (ExecutorService workers = Executors.newFixedThreadPool(2)) {
            Future<?> first = workers.submit(() -> ranking.settleDailyRanking(yesterday));
            Future<?> second = workers.submit(() -> ranking.settleDailyRanking(yesterday));
            first.get();
            second.get();
        }
        ranking.syncHourly(yesterday, users.getLast(), 100, NOW);
        ranking.settleDailyRanking(yesterday);

        assertThat(accounts.getStanding(users.getFirst()).availablePoints()).isEqualTo(100);
        assertThat(accounts.getStanding(users.getLast()).availablePoints()).isEqualTo(80);
        assertThat(accounts.getStanding(suspended).availablePoints()).isZero();
        String key = "speech-rank:" + yesterday + ":" + users.getFirst();
        assertThat(jdbc.sql("SELECT count(*) FROM points_ledger WHERE idempotency_key=?")
                .param(key).query(Long.class).single()).isOne();
        LeaderboardView fallback = queries.leaderboard(users.getLast());
        assertThat(fallback.statDate()).isEqualTo(yesterday);
        assertThat(fallback.myRankPosition()).isEqualTo(2);
        assertThat(fallback.entries()).hasSize(2);
    }

    @Test
    @DisplayName("七日窗口包含今日实时排名、已到账奖励和缺席空态")
    void readsSevenDays() {
        UUID member = member(true);
        LocalDate historical = TODAY.minusDays(2);
        ranking.syncHourly(historical, member, 12, NOW.minusSeconds(172800));
        ranking.settleDailyRanking(historical);
        ranking.syncHourly(TODAY.minusDays(1), member, 5, NOW.minusSeconds(86400));
        ranking.syncHourly(TODAY, member, 2, NOW);

        List<DailyRankingView> week = queries.weekly(member);
        assertThat(week).hasSize(7);
        assertThat(week.getFirst()).isEqualTo(new DailyRankingView(TODAY, 1, 2, 0, "UNSETTLED"));
        assertThat(week.get(1)).isEqualTo(new DailyRankingView(TODAY.minusDays(1), null, 5, 0, "UNSETTLED"));
        assertThat(week.get(2)).isEqualTo(new DailyRankingView(historical, 1, 12, 100, "SETTLED"));
        assertThat(week.getLast().statDate()).isEqualTo(TODAY.minusDays(6));
        assertThatThrownBy(() -> ranking.settleDailyRanking(TODAY)).isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("空榜结算后收到迟到统计也不会重开该日期")
    void closesEmptyDay() {
        UUID member = member(true);
        LocalDate yesterday = TODAY.minusDays(1);
        ranking.settleDailyRanking(yesterday);

        ranking.syncHourly(yesterday, member, 30, NOW);
        ranking.settleDailyRanking(yesterday);

        assertThat(jdbc.sql("SELECT count(*) FROM speech_daily_stat WHERE stat_date=?")
                .param(yesterday).query(Long.class).single()).isZero();
        assertThat(accounts.getStanding(member).availablePoints()).isZero();
        assertThat(queries.weekly(member).get(1).settlementStatus()).isEqualTo("SETTLED");
    }

    @Test
    @DisplayName("上个统计日的采样不能计入今日")
    void rejectsEarlySample() {
        UUID user = member(true);
        assertThatThrownBy(() -> ranking.syncHourly(TODAY, user, 10, NOW.minusSeconds(86400)))
                .isInstanceOf(BusinessException.class);
    }

    @Test
    @DisplayName("管理员查看未结算日时按有效名次分页，总数覆盖其他页")
    void pagesLiveRanks() {
        UUID first = member(true);
        UUID second = member(true);
        ranking.syncHourly(TODAY, first, 9, NOW);
        ranking.syncHourly(TODAY, second, 5, NOW);

        AdminRankingDay day = admin.day(TODAY, null, PageQuery.of(1, 1));

        assertThat(day.settled()).isFalse();
        assertThat(day.settledAt()).isNull();
        assertThat(day.participantCount()).isEqualTo(2);
        assertThat(day.rankings().items()).singleElement().satisfies(row -> {
            assertThat(row.userId()).isEqualTo(second);
            assertThat(row.rankPosition()).isEqualTo(2);
            assertThat(row.rewardPoints()).isZero();
        });
    }

    @Test
    @WithActor(value = ActorRole.ADMIN, username = "00000000-0000-0000-0000-000000000123")
    @DisplayName("手动补结重放沿用首次的时间与人数，奖励和审计各一条")
    void adminSettlementIsAuditedOnce() {
        LocalDate date = TODAY.minusDays(31);
        UUID speaker = member(true);
        ranking.syncHourly(date, speaker, 7, NOW);

        RankingSettlement first = admin.settle(date);
        RankingSettlement replay = admin.settle(date);
        AdminRankingDay closed = admin.day(date, null, PageQuery.of(0));

        assertThat(first.alreadySettled()).isFalse();
        assertThat(replay.alreadySettled()).isTrue();
        assertThat(replay.settledAt()).isEqualTo(first.settledAt());
        assertThat(replay.settledCount()).isOne();
        assertThat(closed.settled()).isTrue();
        assertThat(closed.rankings().items()).singleElement()
                .satisfies(row -> assertThat(row.rewardPoints()).isEqualTo(100));
        assertThat(accounts.getStanding(speaker).availablePoints()).isEqualTo(100);
        assertThat(jdbc.sql("SELECT count(*) FROM admin_audit_log WHERE action=? AND target_id=?")
                .params(IncentiveAudit.RANKING_SETTLED.code(), date.toString()).query(Integer.class).single()).isOne();
    }

    @Test
    @WithActor(value = ActorRole.ADMIN, username = "00000000-0000-0000-0000-000000000123")
    @DisplayName("运营端口重复补结不追加或改写首次理由")
    void recordsOnlyOriginalReason() {
        LocalDate date = TODAY.minusDays(32);

        operations.settleRankingDay(date, "补结已核对的日榜");
        operations.settleRankingDay(date, "重试");

        assertThat(jdbc.sql("SELECT reason FROM admin_audit_log WHERE action = ? AND target_id = ?")
                .params(IncentiveAudit.RANKING_SETTLED.code(), date.toString()).query(String.class).list())
                .containsExactly("补结已核对的日榜");
    }

    @Test
    @DisplayName("当前 UTC 自然日的手动补结返回业务冲突")
    void deniesPrematureAdminSettlement() {
        assertThatThrownBy(() -> admin.settle(TODAY)).isInstanceOf(ConflictException.class);
    }

    private UUID member(boolean bound) {
        UUID id = UUID.randomUUID();
        String identifier = id.toString().replace("-", "");
        jdbc.sql("""
                INSERT INTO user_account (id, username, display_name, invite_code, status)
                VALUES (?, ?, '🌲会员', ?, 'ACTIVE')
                """).params(id, identifier, identifier.toUpperCase(Locale.ROOT)).update();
        if (bound) {
            jdbc.sql("""
                    INSERT INTO external_identity (id, user_id, provider, external_user_id,
                        external_display_name, verified_at)
                    VALUES (?, ?, 'TELEGRAM', ?, '虚构昵称', now())
                    """).params(UUID.randomUUID(), id,
                    Long.toString(1 + (id.getMostSignificantBits() & Long.MAX_VALUE) / 2)).update();
        }
        return id;
    }
}
