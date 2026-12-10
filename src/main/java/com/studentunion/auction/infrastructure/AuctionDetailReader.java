package com.studentunion.auction.infrastructure;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.auction.application.view.AuctionWinner;
import com.studentunion.auction.application.view.BidEligibility;
import com.studentunion.auction.application.view.BidEntry;
import com.studentunion.auction.application.view.BidPage;
import com.studentunion.auction.application.view.PublicBidder;
import com.studentunion.auction.application.view.Qualification;
import com.studentunion.auction.domain.AuctionSession;
import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.incentive.PointsStanding;

/** 个人投标快照及公开出价人资料的裁剪边界。 */
@Repository
public class AuctionDetailReader {
    private final JdbcClient jdbc;
    private final UserProfileLookup profiles;

    AuctionDetailReader(JdbcClient jdbc, UserProfileLookup profiles) {
        this.jdbc = jdbc;
        this.profiles = profiles;
    }

    /** 按场内唯一出价金额分页，取额外一行判断是否还有下一页。 */
    public BidPage bids(UUID auctionId, @Nullable Long beforeAmount, int limit) {
        String query = "SELECT bidder_user_id, bid_amount, placed_at FROM auction_bid WHERE auction_id = :auctionId";
        if (beforeAmount != null) {
            query += " AND bid_amount < :beforeAmount";
        }
        JdbcClient.StatementSpec select = jdbc.sql(query + " ORDER BY bid_amount DESC LIMIT :rowLimit")
                .param("auctionId", auctionId).param("rowLimit", limit + 1);
        if (beforeAmount != null) {
            select = select.param("beforeAmount", beforeAmount);
        }
        List<RawBid> rows = select.query((rs, row) -> new RawBid(rs.getObject("bidder_user_id", UUID.class),
                rs.getLong("bid_amount"), rs.getTimestamp("placed_at").toInstant())).list();
        boolean hasNext = rows.size() > limit;
        List<RawBid> page = hasNext ? rows.subList(0, limit) : rows;
        Map<UUID, PublicAuthorSummary> people = profiles
                .findPublicAuthors(page.stream().map(RawBid::userId).distinct().toList());
        List<BidEntry> entries = page.stream()
                .map(b -> new BidEntry(publicBidder(people.get(b.userId())), b.amount(), b.at())).toList();
        return new BidPage(entries, hasNext ? page.getLast().amount() : null);
    }

    /** 已授予资格的场次返回中标人脱敏资料；空场或未结算时无结果。 */
    public @Nullable AuctionWinner winner(UUID auctionId, @Nullable UUID winnerId) {
        if (winnerId == null) {
            return null;
        }
        Optional<Qualification> qualification = jdbc.sql("""
                SELECT qualification_code, qualification_name, granted_at FROM auction_qualification WHERE auction_id = ? AND user_id = ?
                """).params(auctionId, winnerId).query((rs, row) -> AuctionBrowseReader.qualification(rs)).optional();
        return qualification
                .map(q -> new AuctionWinner(publicBidder(profiles.findPublicAuthor(winnerId).orElse(null)), q))
                .orElse(null);
    }

    /** 按下次最低出价的差额评估可用资金，同时反映时间、信誉和 Telegram 绑定条件。 */
    public BidEligibility eligibility(AuctionSession session, PointsStanding standing, Instant now) {
        UUID userId = standing.userId();
        boolean bound = profiles.findPublicAuthor(userId).map(PublicAuthorSummary::telegramBound).orElse(false);
        Optional<MyHold> hold = jdbc.sql("""
                SELECT highest_bid_amount, frozen_points FROM auction_participant_hold WHERE auction_id = ? AND user_id = ?
                """).params(session.id(), userId).query((rs, row) -> new MyHold(rs.getLong(1), rs.getLong(2)))
                .optional();
        long frozen = hold.map(MyHold::frozen).orElse(0L);
        Long minimum = session.minNextBidAmount();
        String reason = session.closedReason(now);
        if (reason == null) {
            reason = personalRestriction(bound, standing, minimum, frozen);
        }
        return new BidEligibility(bound, standing.reputationScore(), standing.availablePoints(), frozen,
                hold.map(MyHold::highest).orElse(null), minimum, reason == null, reason);
    }

    private static @Nullable String personalRestriction(boolean bound, PointsStanding standing,
            @Nullable Long minimum, long frozen) {
        if (!bound) {
            return "参与竞拍需要绑定 Telegram";
        }
        if (standing.reputationScore() <= 0) {
            return "参与竞拍需要正信誉值";
        }
        if (minimum == null) {
            return "出价已达到上限";
        }
        if (standing.availablePoints() < minimum - frozen) {
            return "可用积分不足";
        }
        return null;
    }

    private static PublicBidder publicBidder(@Nullable PublicAuthorSummary profile) {
        if (profile == null) {
            return new PublicBidder("会员", null);
        }
        return new PublicBidder(profile.maskedDisplayName(),
                profile.avatarUrl() == null ? null : profile.avatarUrl().value());
    }

    /**
     * 本页出价在补充出价人的公开资料前所需的数据库列。
     *
     * @param userId 提交这笔出价的站内会员标识，用于关联其公开资料
     * @param amount 该笔已接受出价的整数积分总额
     * @param at 服务端受理出价的 UTC 时刻
     */
    private record RawBid(
            UUID userId,
            long amount,
            Instant at) {}

    /**
     * 查询个人出价资格时使用的场内担保快照。
     *
     * @param highest 本人在该场已被接受的最高整数积分报价
     * @param frozen 本人在该场尚未释放的冻结积分，交割或退款后为零
     */
    private record MyHold(long highest, long frozen) {}
}
