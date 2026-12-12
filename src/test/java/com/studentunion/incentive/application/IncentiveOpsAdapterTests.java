package com.studentunion.incentive.application;

import java.math.BigInteger;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import com.studentunion.incentive.api.AccountAdjustmentCommand;
import com.studentunion.incentive.api.IncentiveAccountSnapshot;
import com.studentunion.incentive.api.IncentiveOpsPort;
import com.studentunion.incentive.api.IncentiveStatsSnapshot;
import com.studentunion.incentive.api.ManualAdjustmentSnapshot;
import com.studentunion.incentive.api.PointsLedgerSummary;
import com.studentunion.incentive.api.RankingDaySnapshot;
import com.studentunion.incentive.api.RankingEntrySnapshot;
import com.studentunion.incentive.api.RankingSettlementSnapshot;
import com.studentunion.incentive.application.ledger.AdminAccountQueries;
import com.studentunion.incentive.application.ledger.ManualAdjustmentService;
import com.studentunion.incentive.application.ledger.view.AdjustmentReceipt;
import com.studentunion.incentive.application.ledger.view.AdminAccountSnapshot;
import com.studentunion.incentive.application.operations.view.AdminIncentiveStats;
import com.studentunion.incentive.application.personal.view.PointsLedgerEntry;
import com.studentunion.incentive.application.ranking.RankingAdminService;
import com.studentunion.incentive.application.ranking.view.AdminRankingDay;
import com.studentunion.incentive.application.ranking.view.AdminRankingEntry;
import com.studentunion.incentive.application.ranking.view.RankingSettlement;
import com.studentunion.incentive.domain.adjustment.AdjustmentDirection;
import com.studentunion.incentive.domain.adjustment.AdjustmentKind;
import com.studentunion.incentive.domain.adjustment.ManualAdjustment;
import com.studentunion.incentive.infrastructure.operations.IncentiveStatsReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@DisplayName("激励运营端口")
class IncentiveOpsAdapterTests {
    private static final LocalDate DAY = LocalDate.of(2026, 5, 1);
    private static final Instant NOW = Instant.parse("2026-05-02T00:05:00Z");

    private final UUID userId = UUID.randomUUID();
    private final CurrentUser admin = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.ADMIN));
    private final IncentiveStatsReader stats = mock();
    private final IncentiveSyncService sync = mock();
    private final AdminAccountQueries accounts = mock();
    private final ManualAdjustmentService adjustments = mock();
    private final RankingAdminService rankings = mock();
    private final IncentiveOpsPort port = new IncentiveOpsAdapter(stats, sync, accounts, adjustments, rankings);

    @Test
    @DisplayName("汇总保留跨账户积分精度和尚无日结的空日期")
    void stats() {
        BigInteger available = BigInteger.valueOf(Long.MAX_VALUE).add(BigInteger.TEN);
        when(stats.stats()).thenReturn(new AdminIncentiveStats(3, available, BigInteger.ONE, 2, 4, 5, null));

        assertThat(port.stats()).isEqualTo(new IncentiveStatsSnapshot(3, available, BigInteger.ONE, 2, 4, 5, null));
    }

    @Nested
    @DisplayName("账户核对与人工调账")
    class Accounts {
        @Test
        @DisplayName("仅请求积分流水首页五条，保留冻结变动和原有顺序")
        void accountSnapshot() {
            PageQuery recent = PageQuery.of(0, 5);
            var freeze = new PointsLedgerEntry(UUID.randomUUID(), "AUCTION_FREEZE", -200, 200, 100, 200,
                    "AUCTION", UUID.randomUUID(), "担保", NOW);
            var credit = new PointsLedgerEntry(UUID.randomUUID(), "MANUAL_CREDIT", 300, 0, 300, 0,
                    "MEMBER", userId, "人工订正", NOW.minusSeconds(30));
            when(accounts.account(userId)).thenReturn(new AdminAccountSnapshot(userId, 100, 200, 5, 2, 3));
            when(accounts.points(userId, recent)).thenReturn(new PageResult<>(List.of(freeze, credit), recent, 2));

            IncentiveAccountSnapshot result = port.accountSnapshot(userId);

            assertThat(result).isEqualTo(new IncentiveAccountSnapshot(userId, 100, 200, 5, List.of(
                    new PointsLedgerSummary(freeze.id(), "AUCTION_FREEZE", -200, 200, NOW),
                    new PointsLedgerSummary(credit.id(), "MANUAL_CREDIT", 300, 0, credit.occurredAt()))));
        }

        @ParameterizedTest
        @CsvSource({"POINTS,CREDIT,125", "POINTS,DEBIT,75", "REPUTATION,CREDIT,125", "REPUTATION,DEBIT,75"})
        @DisplayName("按账本与方向建立领域命令，透传业务键和操作员并返回原始分录余额")
        void adjusts(AdjustmentKind kind, AdjustmentDirection direction, long after) {
            UUID entryId = UUID.randomUUID();
            var command = new ManualAdjustment(kind, direction, 25, "adj-31", "差额核对");
            when(adjustments.adjust(userId, command, admin))
                    .thenReturn(new AdjustmentReceipt(entryId, userId, kind, direction, 25, 100, after));

            var request = new AccountAdjustmentCommand(kind.name(), direction.name(), 25, "adj-31", "差额核对");
            ManualAdjustmentSnapshot result = port.adjustAccount(userId, request, admin);

            assertThat(result).isEqualTo(new ManualAdjustmentSnapshot(entryId, userId, kind.name(), direction.name(),
                    25, 100, after));
        }

        @ParameterizedTest
        @CsvSource({"FROZEN,CREDIT", "points,DEBIT", "0,CREDIT", "POINTS,ADD", "REPUTATION,debit", "POINTS,1"})
        @DisplayName("账本或方向不在白名单内时拒绝记账")
        void rejectsInvalidNames(String kind, String direction) {
            assertThatThrownBy(() -> port.adjustAccount(userId, kind, direction, 25, "adj-31", "差额核对", admin))
                    .isInstanceOf(BusinessException.class);

            verifyNoInteractions(adjustments);
        }

        @Test
        @DisplayName("非管理员不能发起人工调账")
        void rejectsReviewer() {
            var reviewer = new CurrentUser(UUID.randomUUID().toString(), Set.of(ActorRole.REVIEWER));

            assertThatThrownBy(() -> port.adjustAccount(userId, "POINTS", "CREDIT", 1, "adj-31", "差额核对", reviewer))
                    .isInstanceOf(ForbiddenException.class);

            verifyNoInteractions(adjustments);
        }
    }

    @Nested
    @DisplayName("发言采样与日榜")
    class Rankings {
        @Test
        @DisplayName("透传 Telegram 长整型标识、统计日、累计量和跨日采样时间")
        void syncSpeechSample() {
            port.syncSpeechSample(5_000_000_001L, DAY, 89, NOW);

            verify(sync).speech(5_000_000_001L, DAY, 89, NOW);
        }

        @Test
        @DisplayName("关键词分页保留全榜名次和人数，分页总数单独取匹配量")
        void filteredRanking() {
            PageQuery page = PageQuery.of(1, 2);
            var row = new AdminRankingEntry(DAY, userId, 12, 90, 25, "member");
            when(rankings.day(DAY, "mem", page)).thenReturn(
                    new AdminRankingDay(DAY, true, NOW, 25, new PageResult<>(List.of(row), page, 3)));

            RankingDaySnapshot day = port.rankingDay(DAY, "mem", page);

            var entry = new RankingEntrySnapshot(userId, "member", 12, 90, 25);
            assertThat(day).isEqualTo(new RankingDaySnapshot(DAY, true, NOW, 25,
                    new PageResult<>(List.of(entry), page, 3)));
        }

        @ParameterizedTest
        @ValueSource(booleans = {false, true})
        @DisplayName("补结透传首次结算时间、人数和是否重放")
        void settleRankingDay(boolean replay) {
            when(rankings.settle(DAY)).thenReturn(new RankingSettlement(DAY, replay, NOW, 15));

            assertThat(port.settleRankingDay(DAY)).isEqualTo(new RankingSettlementSnapshot(DAY, replay, NOW, 15));
        }
    }
}
