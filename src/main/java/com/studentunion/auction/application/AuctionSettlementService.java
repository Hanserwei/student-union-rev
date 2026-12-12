package com.studentunion.auction.application;

import java.time.Clock;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.auction.domain.AuctionSession;
import com.studentunion.auction.domain.AuctionSessions;
import com.studentunion.auction.domain.ParticipantHold;
import com.studentunion.auction.infrastructure.AuctionParticipation;
import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 到期结算以场次为事务边界，逐人处理完毕才提交资金、资格和场次终态。 */
@Service
public class AuctionSettlementService {
    private final AuctionSessions sessions;
    private final AuctionParticipation participants;
    private final PointsAccountPort points;
    private final Clock clock;

    AuctionSettlementService(AuctionSessions sessions, AuctionParticipation participants, PointsAccountPort points,
            Clock clock) {
        this.sessions = sessions;
        this.participants = participants;
        this.points = points;
        this.clock = clock;
    }

    /**
     * 尝试结算指定场次；空场正常结束，尚未到期、已取消及重复结算均安全返回。
     * @throws ResourceNotFoundException 场次不存在
     */
    @Transactional
    public void settle(UUID auctionId) {
        AuctionSession session = sessions.lockById(auctionId)
                .orElseThrow(() -> new ResourceNotFoundException("找不到拍卖场次"));
        settleLocked(session, clock.instant());
    }

    /** 调用方持有场次行锁。定时任务对未到期和重复结算幂等，管理端可据返回值报告冲突。 */
    boolean settleLocked(AuctionSession session, Instant now) {
        UUID auctionId = session.id();
        if (!session.settleIfDue(now)) {
            return false;
        }
        // 以实际获发资格的持仓为准，成交额包含同一会员历次加价已冻结的全部积分。
        UUID winnerUserId = null;
        long winningAmount = 0;
        for (ParticipantHold hold : participants.held(auctionId)) {
            UUID userId = hold.userId();
            boolean winner = userId.equals(session.highestBidderUserId());
            if (winner) {
                points.settleAuctionWin(userId, auctionId, hold.bidId(), hold.frozenPoints(),
                        "auction-win:" + auctionId + ":" + userId);
                participants.grant(auctionId, userId, session.rules(), now);
                winnerUserId = userId;
                winningAmount = hold.frozenPoints();
            } else {
                points.refundAuctionFreeze(userId, auctionId, hold.bidId(), hold.frozenPoints(),
                        "auction-refund:" + auctionId + ":" + userId);
            }
            participants.closeHold(auctionId, userId, winner, now);
        }
        // 只有实际授予资格的持仓与最高出价一致时才允许提交交割事件和资金流水。
        if (!Objects.equals(session.highestBidderUserId(), winnerUserId)
                || winningAmount != session.winningAmount()) {
            throw new ConflictException("交割持仓与最高出价不一致");
        }
        sessions.save(session);
        return true;
    }
}
