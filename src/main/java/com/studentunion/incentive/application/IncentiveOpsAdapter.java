package com.studentunion.incentive.application;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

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

/** 核账与日榜操作需要管理员身份。后台巡检和可信采集不依赖交互式操作员上下文。 */
@Service
class IncentiveOpsAdapter implements IncentiveOpsPort {
    private static final String ADMIN_ONLY = "hasRole(T(com.studentunion.shared.domain.ActorRole).ADMIN.roleName())";
    private static final PageQuery RECENT_POINTS = PageQuery.of(0, 5);

    private final IncentiveStatsReader statsReader;
    private final IncentiveSyncService sync;
    private final AdminAccountQueries accounts;
    private final ManualAdjustmentService adjustments;
    private final RankingAdminService rankings;

    IncentiveOpsAdapter(IncentiveStatsReader statsReader, IncentiveSyncService sync, AdminAccountQueries accounts,
            ManualAdjustmentService adjustments, RankingAdminService rankings) {
        this.statsReader = statsReader;
        this.sync = sync;
        this.accounts = accounts;
        this.adjustments = adjustments;
        this.rankings = rankings;
    }

    /** {@inheritDoc} */
    @Override
    public IncentiveStatsSnapshot stats() {
        AdminIncentiveStats stats = statsReader.stats();
        return new IncentiveStatsSnapshot(stats.totalAccounts(), stats.totalAvailablePoints(),
                stats.totalFrozenPoints(),
                stats.activeActivities(), stats.enabledTasks(), stats.unsettledSpeechDays(),
                stats.latestSettledSpeechDate());
    }

    /** {@inheritDoc} */
    @Override
    public void syncSpeechSample(long telegramUserId, LocalDate statDate, int messageCount, Instant sampledAt) {
        sync.speech(telegramUserId, statDate, messageCount, sampledAt);
    }

    /**
     * {@inheritDoc}
     * 两次读取共用可重复读事务，防止并发入账使余额和最近流水来自不同快照。
     */
    @Override
    @PreAuthorize(ADMIN_ONLY)
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IncentiveAccountSnapshot accountSnapshot(UUID userId) {
        AdminAccountSnapshot account = accounts.account(userId);
        List<PointsLedgerSummary> entries = accounts.points(userId, RECENT_POINTS).items().stream()
                .map(IncentiveOpsAdapter::summary)
                .toList();
        return new IncentiveAccountSnapshot(account.userId(), account.availablePoints(), account.frozenPoints(),
                account.reputationScore(), entries);
    }

    /** {@inheritDoc} */
    @Override
    public ManualAdjustmentSnapshot adjustAccount(UUID userId, AccountAdjustmentCommand command, CurrentUser actor) {
        if (!actor.hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("只有管理员可以人工调账");
        }
        var adjustment = new ManualAdjustment(parseKind(command.kind()), parseDirection(command.direction()),
                command.amount(), command.idempotencyKey(), command.reason());
        AdjustmentReceipt receipt = adjustments.adjust(userId, adjustment, actor);
        return new ManualAdjustmentSnapshot(receipt.ledgerEntryId(), receipt.userId(), receipt.kind().name(),
                receipt.direction().name(), receipt.amount(), receipt.balanceBefore(), receipt.balanceAfter());
    }

    /** {@inheritDoc} */
    @Override
    @PreAuthorize(ADMIN_ONLY)
    public RankingDaySnapshot rankingDay(LocalDate statDate, @Nullable String query, PageQuery page) {
        AdminRankingDay day = rankings.day(statDate, query, page);
        PageResult<AdminRankingEntry> result = day.rankings();
        List<RankingEntrySnapshot> entries = result.items().stream().map(IncentiveOpsAdapter::entry).toList();
        return new RankingDaySnapshot(day.statDate(), day.settled(), day.settledAt(), day.participantCount(),
                new PageResult<>(entries, result.query(), result.totalElements()));
    }

    /** {@inheritDoc} */
    @Override
    @PreAuthorize(ADMIN_ONLY)
    public RankingSettlementSnapshot settleRankingDay(LocalDate statDate) {
        return settlement(rankings.settle(statDate));
    }

    /** {@inheritDoc} */
    @Override
    @PreAuthorize(ADMIN_ONLY)
    public RankingSettlementSnapshot settleRankingDay(LocalDate statDate, String reason) {
        if (reason.isBlank() || reason.codePointCount(0, reason.length()) > 500) {
            throw new BusinessException("补结原因须为 1 至 500 个字符且不能全为空白");
        }
        return settlement(rankings.settle(statDate, reason));
    }

    private static RankingSettlementSnapshot settlement(RankingSettlement result) {
        return new RankingSettlementSnapshot(result.statDate(), result.alreadySettled(), result.settledAt(),
                result.settledCount());
    }

    private static PointsLedgerSummary summary(PointsLedgerEntry entry) {
        return new PointsLedgerSummary(entry.id(), entry.entryType(), entry.availableDelta(), entry.frozenDelta(),
                entry.occurredAt());
    }

    private static RankingEntrySnapshot entry(AdminRankingEntry entry) {
        return new RankingEntrySnapshot(entry.userId(), entry.username(), entry.rankPosition(), entry.messageCount(),
                entry.rewardPoints());
    }

    private static AdjustmentKind parseKind(String kind) {
        return switch (kind) {
            case "POINTS" -> AdjustmentKind.POINTS;
            case "REPUTATION" -> AdjustmentKind.REPUTATION;
            case null, default -> throw new BusinessException("调账账本须为 POINTS 或 REPUTATION");
        };
    }

    private static AdjustmentDirection parseDirection(String direction) {
        return switch (direction) {
            case "CREDIT" -> AdjustmentDirection.CREDIT;
            case "DEBIT" -> AdjustmentDirection.DEBIT;
            case null, default -> throw new BusinessException("调账方向须为 CREDIT 或 DEBIT");
        };
    }
}
