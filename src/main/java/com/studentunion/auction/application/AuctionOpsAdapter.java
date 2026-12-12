package com.studentunion.auction.application;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.auction.api.AuctionBrief;
import com.studentunion.auction.api.AuctionCancellationSnapshot;
import com.studentunion.auction.api.AuctionChangeSnapshot;
import com.studentunion.auction.api.AuctionDetailSnapshot;
import com.studentunion.auction.api.AuctionOpsPort;
import com.studentunion.auction.api.AuctionStatsSnapshot;
import com.studentunion.auction.application.admin.AuctionCancellationReceipt;
import com.studentunion.auction.application.admin.AuctionChangeReceipt;
import com.studentunion.auction.application.admin.view.AdminAuctionDetail;
import com.studentunion.auction.application.admin.view.AdminAuctionStats;
import com.studentunion.auction.application.admin.view.AdminAuctionSummary;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.auction.infrastructure.AdminAuctionReader;
import com.studentunion.shared.domain.ActorRole;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.domain.OperationReason;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ForbiddenException;

/** 场次明细受管理权限约束。后台巡检可独立取得汇总，写操作沿用场次服务的行锁和审计。 */
@Service
class AuctionOpsAdapter implements AuctionOpsPort {
    private static final String ADMIN_ONLY = "hasRole(T(com.studentunion.shared.domain.ActorRole).ADMIN.roleName())";

    private final AdminAuctionReader reader;
    private final AuctionAdminService service;

    AuctionOpsAdapter(AdminAuctionReader reader, AuctionAdminService service) {
        this.reader = reader;
        this.service = service;
    }

    /** {@inheritDoc} */
    @Override
    public AuctionStatsSnapshot stats() {
        AdminAuctionStats stats = reader.stats();
        return new AuctionStatsSnapshot(stats.scheduledCount(), stats.activeOpenCount(),
                stats.duePendingSettlementCount(), stats.settledCount(), stats.cancelledCount(),
                stats.totalHeldPoints());
    }

    /** {@inheritDoc} */
    @Override
    @PreAuthorize(ADMIN_ONLY)
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResult<AuctionBrief> listAuctions(@Nullable String status, PageQuery page) {
        PageResult<AdminAuctionSummary> result = reader.list(parseStatus(status), null, null, page);
        Map<UUID, Long> counts = reader
                .bidderCounts(result.items().stream().map(AdminAuctionSummary::auctionId).toList());
        List<AuctionBrief> items = result.items().stream()
                .map(row -> brief(row, counts.getOrDefault(row.auctionId(), 0L))).toList();
        return new PageResult<>(items, result.query(), result.totalElements());
    }

    /** {@inheritDoc} */
    @Override
    @PreAuthorize(ADMIN_ONLY)
    public AuctionDetailSnapshot auctionDetail(UUID auctionId) {
        AdminAuctionDetail detail = reader.detail(auctionId);
        return new AuctionDetailSnapshot(
                detail.auctionId(), detail.title(), detail.status().name(), detail.version(),
                detail.rules().startingPrice(), detail.highestBidAmount(), detail.bidCount(),
                detail.heldCount(), detail.heldPointsTotal(),
                detail.startsAt(), detail.scheduledEndsAt(), detail.effectiveEndsAt());
    }

    /** {@inheritDoc} */
    @Override
    public AuctionChangeSnapshot activate(UUID auctionId, long expectedVersion, CurrentUser actor) {
        requireAdmin(actor);
        return change(service.activate(auctionId, expectedVersion, actor));
    }

    /** {@inheritDoc} */
    @Override
    public AuctionChangeSnapshot activate(UUID auctionId, long expectedVersion, String reason, CurrentUser actor) {
        requireAdmin(actor);
        requireReason(reason);
        return change(service.activate(auctionId, expectedVersion, reason, actor));
    }

    /** {@inheritDoc} */
    @Override
    public AuctionChangeSnapshot settleNow(UUID auctionId, long expectedVersion, CurrentUser actor) {
        requireAdmin(actor);
        return change(service.settleNow(auctionId, expectedVersion, actor));
    }

    /** {@inheritDoc} */
    @Override
    public AuctionChangeSnapshot settleNow(UUID auctionId, long expectedVersion, String reason, CurrentUser actor) {
        requireAdmin(actor);
        requireReason(reason);
        return change(service.settleNow(auctionId, expectedVersion, reason, actor));
    }

    /** {@inheritDoc} */
    @Override
    public AuctionCancellationSnapshot cancel(UUID auctionId, long expectedVersion, String reason, CurrentUser actor) {
        requireAdmin(actor);
        requireReason(reason);
        AuctionCancellationReceipt receipt = service.cancel(auctionId, expectedVersion, reason, actor);
        return new AuctionCancellationSnapshot(receipt.auctionId(), receipt.status().name(), receipt.version(),
                receipt.refundedCount(), receipt.refundedPointsTotal());
    }

    private static void requireReason(String reason) {
        if (!OperationReason.valid(reason)) {
            throw new BusinessException("竞拍操作原因须为 1 至 500 个字符且不能全为空白");
        }
    }

    private static @Nullable AuctionStatus parseStatus(@Nullable String status) {
        try {
            return status == null ? null : AuctionStatus.valueOf(status);
        } catch (IllegalArgumentException invalid) {
            throw new BusinessException("竞拍场次状态无效");
        }
    }

    private static AuctionBrief brief(AdminAuctionSummary row, long bidderCount) {
        return new AuctionBrief(row.auctionId(), row.title(), row.status().name(), row.version(),
                row.highestBidAmount(), row.bidCount(), bidderCount, row.startsAt(), row.effectiveEndsAt());
    }

    private static AuctionChangeSnapshot change(AuctionChangeReceipt receipt) {
        return new AuctionChangeSnapshot(receipt.auctionId(), receipt.status().name(), receipt.version());
    }

    private static void requireAdmin(CurrentUser actor) {
        if (!actor.hasRole(ActorRole.ADMIN)) {
            throw new ForbiddenException("只有管理员可以变更竞拍场次");
        }
    }
}
