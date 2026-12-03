package com.studentunion.auction.application;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.jspecify.annotations.Nullable;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.auction.application.browse.AuctionCard;
import com.studentunion.auction.application.browse.LobbyTab;
import com.studentunion.auction.application.browse.MyAuction;
import com.studentunion.auction.application.browse.MyAuctionTab;
import com.studentunion.auction.application.view.AuctionDetail;
import com.studentunion.auction.application.view.BidPage;
import com.studentunion.auction.domain.AuctionSession;
import com.studentunion.auction.domain.AuctionSessions;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.auction.infrastructure.AuctionBrowseReader;
import com.studentunion.auction.infrastructure.AuctionDetailReader;
import com.studentunion.incentive.PointsAccountPort;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.ResourceNotFoundException;

/** 会员竞拍查询；在一致的数据库快照中计算榜单、资金与参拍资格。 */
@Service
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AuctionQueries {
    private final AuctionSessions sessions;
    private final AuctionBrowseReader browse;
    private final AuctionDetailReader details;
    private final PointsAccountPort points;
    private final Clock clock;

    AuctionQueries(AuctionSessions sessions, AuctionBrowseReader browse, AuctionDetailReader details,
            PointsAccountPort points, Clock clock) {
        this.sessions = sessions;
        this.browse = browse;
        this.details = details;
        this.points = points;
        this.clock = clock;
    }

    /** 分页返回大厅卡片，包含场次的实时可出价标记。 */
    public PageResult<AuctionCard> lobby(LobbyTab tab, PageQuery page) {
        return browse.lobby(tab, page, clock.instant());
    }

    /** 分页返回该账号真实参与的场次及已获资格。 */
    public PageResult<MyAuction> mine(UUID userId, MyAuctionTab tab, PageQuery page) {
        return browse.mine(userId, tab, page, clock.instant());
    }

    /** 返回本场详情、出价历史、结算结果和会员资金快照。
     * @throws ResourceNotFoundException 场次不存在
     */
    public AuctionDetail detail(UUID auctionId, UUID userId) {
        AuctionSession session = published(auctionId);
        Instant now = clock.instant();
        return new AuctionDetail(browse.card(auctionId, now), session.itemDescription(), session.rulesText(),
                session.noticeText(), session.rules(), session.scheduledEndsAt(), session.totalExtendedSeconds(),
                session.rules().maxTotalExtensionSeconds() - session.totalExtendedSeconds(), details.bids(auctionId, null, 10).items(),
                session.status() == AuctionStatus.SETTLED ? details.winner(auctionId, session.highestBidderUserId()) : null,
                details.eligibility(session, points.getStanding(userId), now));
    }

    /**
     * 从给定金额之后继续读取出价榜。场内金额唯一，可在有新出价时稳定翻页。
     * @throws ResourceNotFoundException 场次不存在
     */
    public BidPage bidHistory(UUID auctionId, @Nullable Long beforeAmount, PageQuery limit) {
        published(auctionId);
        return details.bids(auctionId, beforeAmount, limit.size());
    }

    /** 上架前仅运营端可见，详情与独立出价历史均以同一条件裁剪。 */
    private AuctionSession published(UUID id) {
        return sessions.findById(id).filter(session -> session.status() != AuctionStatus.SCHEDULED)
                .orElseThrow(() -> new ResourceNotFoundException("找不到拍卖场次"));
    }
}
