package com.studentunion.auction.application;

import java.math.BigInteger;
import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.auction.application.view.BidReceipt;
import com.studentunion.auction.domain.AuctionSession;
import com.studentunion.auction.domain.AuctionSessions;
import com.studentunion.auction.infrastructure.AuctionParticipation;
import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ConflictException;
import com.studentunion.shared.error.ForbiddenException;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 将同场出价、增量冻结和防狙击延时纳入同一事务。 */
@Service
public class AuctionBiddingService {
    private final AuctionSessions sessions;
    private final AuctionParticipation participants;
    private final PointsAccountPort points;
    private final UserProfileLookup profiles;
    private final Clock clock;

    AuctionBiddingService(AuctionSessions sessions, AuctionParticipation participants, PointsAccountPort points,
            UserProfileLookup profiles, Clock clock) {
        this.sessions = sessions;
        this.participants = participants;
        this.points = points;
        this.profiles = profiles;
        this.clock = clock;
    }

    /**
     * 返回已接受的出价；场内冻结只增加至本次承诺的总价。
     * @throws ForbiddenException 账号未绑定 Telegram 或信誉未达门槛
     * @throws BusinessException 尚未开始、出价未达下限或可用积分不足
     * @throws com.studentunion.shared.error.ConflictException 等待行锁期间场次已结束
     */
    @Transactional
    public BidReceipt placeBid(UUID auctionId, UUID userId, long amount) {
        AuctionSession session = sessions.lockById(auctionId)
                .orElseThrow(() -> new ResourceNotFoundException("找不到拍卖场次"));
        Instant now = clock.instant();
        session.requireOpen(now);
        if (!profiles.findPublicAuthor(userId).map(PublicAuthorSummary::telegramBound).orElse(false)) {
            throw new ForbiddenException("参与竞拍需要绑定 Telegram");
        }
        if (points.getStanding(userId).reputationScore() <= 0) {
            throw new ForbiddenException("参与竞拍需要正信誉值");
        }
        int extension = session.acceptBid(userId, amount, now);
        // 同场全部写入均持场次锁，可以基于锁内读取的冻结额安全求差。
        long delta = amount - participants.frozen(auctionId, userId);
        // 退款审计以 Long 记录整场总额。普通金额的上界已能证明安全，仅对大额场次读取精确汇总。
        if (session.needsHoldTotalCheck()
                && participants.heldPointsTotal(auctionId).compareTo(BigInteger.valueOf(Long.MAX_VALUE - delta)) > 0) {
            throw new ConflictException("本次新增冻结将超出整场可核算的退款总额");
        }
        UUID bidId = UUID.randomUUID();
        points.freezeForAuction(userId, auctionId, bidId, delta, "auction-freeze:" + bidId);
        BidReceipt receipt = new BidReceipt(bidId, amount, delta, amount, extension, session.effectiveEndsAt(), now);
        participants.recordBid(auctionId, userId, receipt);
        sessions.save(session);
        return receipt;
    }
}
