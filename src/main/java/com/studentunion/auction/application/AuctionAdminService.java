package com.studentunion.auction.application;

import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.auction.AuctionActivatedEvent;
import com.studentunion.auction.application.admin.AuctionCancellationReceipt;
import com.studentunion.auction.application.admin.AuctionChangeReceipt;
import com.studentunion.auction.domain.AuctionConfiguration;
import com.studentunion.auction.domain.AuctionSession;
import com.studentunion.auction.domain.AuctionSessions;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.auction.domain.ParticipantHold;
import com.studentunion.auction.infrastructure.AuctionParticipation;
import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.shared.audit.AdminAuditRecorder;
import com.studentunion.shared.audit.AuditAction;
import com.studentunion.shared.domain.CurrentUser;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.AggregateVersions;

/** 场次治理与会员出价、定时结算共用场次行锁。资金、持仓、场次与操作审计一并提交。 */
@Service
@Transactional
public class AuctionAdminService {
    private final AuctionSessions sessions;
    private final AuctionParticipation participants;
    private final PointsAccountPort points;
    private final AuctionSettlementService settlement;
    private final AdminAuditRecorder audit;
    private final Clock clock;
    private final ApplicationEventPublisher events;

    AuctionAdminService(AuctionSessions sessions, AuctionParticipation participants, PointsAccountPort points,
            AuctionSettlementService settlement, AdminAuditRecorder audit, Clock clock,
            ApplicationEventPublisher events) {
        this.sessions = sessions;
        this.participants = participants;
        this.points = points;
        this.settlement = settlement;
        this.audit = audit;
        this.clock = clock;
        this.events = events;
    }

    /**
     * 默认保存为待上架场次；直接上架同样受截止时间约束。
     * @throws BusinessException 初始状态不是待上架或已上架
     */
    public AuctionChangeReceipt create(AuctionConfiguration config, AuctionStatus initialStatus,
            @Nullable Long expectedVersion, CurrentUser actor) {
        AggregateVersions.requireNew(expectedVersion);
        AuctionSession session = AuctionSession.schedule(config);
        return switch (initialStatus) {
            case ACTIVE -> activateAndSave(session, AuctionAudit.AUCTION_CREATED, actor, null);
            case SCHEDULED -> save(session, AuctionAudit.AUCTION_CREATED, actor);
            default -> throw new BusinessException("新建场次只能选择待上架或已上架");
        };
    }

    /**
     * 更新场次配置并保留未显式替换的规则。
     * @throws ConflictException 版本已变更、已开拍、已有出价或已关闭
     */
    public AuctionChangeReceipt revise(UUID id, AuctionConfiguration config, long expectedVersion, CurrentUser actor) {
        AuctionSession session = locked(id, expectedVersion);
        session.reviseBeforeBids(config, clock.instant());
        return save(session, AuctionAudit.AUCTION_UPDATED, actor);
    }

    /**
     * 上架当前版本的预备场次。
     * @throws ConflictException 版本、状态或截止时间不满足上架条件
     */
    public AuctionChangeReceipt activate(UUID id, long expectedVersion, CurrentUser actor) {
        return activate(id, expectedVersion, null, actor);
    }

    /**
     * 保留调用方提供的上架理由，未收集理由的既有入口留空。
     * @throws ConflictException 版本、状态或截止时间不满足上架条件
     */
    public AuctionChangeReceipt activate(UUID id, long expectedVersion, @Nullable String reason, CurrentUser actor) {
        AuctionSession session = locked(id, expectedVersion);
        return activateAndSave(session, AuctionAudit.AUCTION_ACTIVATED, actor, reason);
    }

    /**
     * 取消场次并退回所有参与者的实际冻结，最高出价事实保留。
     * @throws ConflictException 版本已变更、已结算或已取消
     */
    public AuctionCancellationReceipt cancel(UUID auctionId, long expectedVersion, String reason, CurrentUser actor) {
        AuctionSession session = locked(auctionId, expectedVersion);
        session.cancel();
        Instant now = clock.instant();
        // 多个场次可能同时释放同一批会员的资金。与定时结算一致，按数据库 UUID 升序取得账户锁。
        List<ParticipantHold> held = participants.held(auctionId);
        long total = refundableTotal(held);
        for (ParticipantHold hold : held) {
            UUID userId = hold.userId();
            points.refundAuctionFreeze(userId, auctionId, hold.bidId(), hold.frozenPoints(),
                    "auction-cancel-refund:" + auctionId + ":" + userId);
            participants.closeHold(auctionId, userId, false, now);
        }
        AuctionSession saved = sessions.save(session);
        long version = Objects.requireNonNull(saved.version());
        audit.record(actor, AuctionAudit.AUCTION_CANCELLED, auctionId.toString(), null, reason,
                Map.of("auctionStatus", saved.status().name(), "version", version,
                        "refundedCount", held.size(), "refundedPointsTotal", total));
        return new AuctionCancellationReceipt(auctionId, saved.status(), version, held.size(), total);
    }

    /**
     * 取得出价和交割共用的行锁后，核对零参与历史并将删除和审计一并提交。
     * @throws ResourceNotFoundException 场次不存在
     * @throws ConflictException 版本过期、状态不可删除或存在资金、资格历史
     */
    public void delete(UUID id, long expectedVersion, String reason, CurrentUser actor) {
        AuctionSession session = locked(id, expectedVersion);
        session.requireDeletable();
        if (participants.hasHistory(id)) {
            throw new ConflictException("场次存在出价、持仓或中标资格记录，无法删除");
        }
        sessions.delete(session);
        audit.record(actor, AuctionAudit.AUCTION_DELETED, id.toString(), null, reason,
                Map.of("title", session.title(), "auctionStatus", session.status().name(), "version", expectedVersion));
    }

    /**
     * 管理员按期交割，空场也能正常关闭。
     * @throws ConflictException 版本已变化、场次未到期或已关闭
     */
    public AuctionChangeReceipt settleNow(UUID auctionId, long expectedVersion, CurrentUser actor) {
        return settleNow(auctionId, expectedVersion, null, actor);
    }

    /**
     * 在交割事务内记录人工操作原因，未收集理由的既有入口留空。
     * @throws ConflictException 版本已变化、场次未到期或已关闭
     */
    public AuctionChangeReceipt settleNow(UUID auctionId, long expectedVersion, @Nullable String reason,
            CurrentUser actor) {
        AuctionSession session = locked(auctionId, expectedVersion);
        if (session.status() != AuctionStatus.ACTIVE) {
            throw new ConflictException("只有已上架且尚未结算的场次可结算");
        }
        if (!settlement.settleLocked(session, clock.instant())) {
            throw new ConflictException("场次尚未到达实际截止时间");
        }
        AuctionChangeReceipt receipt = receipt(session);
        Map<String, Object> detail = new HashMap<>(Map.of("version", receipt.version(), "auctionStatus", "SETTLED"));
        UUID winner = session.highestBidderUserId();
        if (winner != null) {
            detail.put("winnerUserId", winner);
        }
        audit.record(actor, AuctionAudit.AUCTION_SETTLED, auctionId.toString(), null, reason, detail);
        return receipt;
    }

    /** 退款回执和审计以 Long 记录合计，在首笔转账前校验所有持仓之和可表示。 */
    private static long refundableTotal(List<ParticipantHold> held) {
        long total = 0;
        for (ParticipantHold hold : held) {
            if (hold.frozenPoints() > Long.MAX_VALUE - total) {
                throw new ConflictException("场次退款合计超出可审计的金额上限");
            }
            total += hold.frozenPoints();
        }
        return total;
    }

    private AuctionSession locked(UUID id, long expectedVersion) {
        AuctionSession session = sessions.lockById(id).orElseThrow(() -> new ResourceNotFoundException("找不到拍卖场次"));
        AggregateVersions.require(session, expectedVersion);
        return session;
    }

    /** 仅在实际激活的事务中登记事件，避免修订已上架场次时再次通知。 */
    private AuctionChangeReceipt activateAndSave(AuctionSession session, AuditAction action, CurrentUser actor,
            @Nullable String reason) {
        Instant now = clock.instant();
        session.activate(now);
        AuctionChangeReceipt receipt = save(session, action, actor, reason);
        events.publishEvent(new AuctionActivatedEvent(UUID.randomUUID(), receipt.auctionId(), session.title(),
                session.rules().startingPrice(), session.effectiveEndsAt(), now));
        return receipt;
    }

    private AuctionChangeReceipt save(AuctionSession session, AuditAction action, CurrentUser actor) {
        return save(session, action, actor, null);
    }

    private AuctionChangeReceipt save(AuctionSession session, AuditAction action, CurrentUser actor,
            @Nullable String reason) {
        AuctionChangeReceipt receipt = receipt(sessions.save(session));
        audit.record(actor, action, receipt.auctionId().toString(), null, reason,
                Map.of("version", receipt.version(), "auctionStatus", receipt.status().name()));
        return receipt;
    }

    private static AuctionChangeReceipt receipt(AuctionSession session) {
        return new AuctionChangeReceipt(session.id(), session.status(), Objects.requireNonNull(session.version()));
    }
}
