package com.studentunion.auction.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.auction.application.browse.AuctionCard;
import com.studentunion.auction.application.browse.LobbyTab;
import com.studentunion.auction.application.browse.MyAuction;
import com.studentunion.auction.application.browse.MyAuctionTab;
import com.studentunion.auction.application.view.Qualification;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.shared.domain.ExternalUrl;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;

/** 大厅与个人记录采用同一可出价时间窗；计数与明细由调用方只读事务提供一致快照。 */
@Repository
public class AuctionBrowseReader {
    private static final String OPEN = "(s.status='ACTIVE' AND s.starts_at<=:now AND s.effective_ends_at>:now)";
    private static final String CARD = """
            s.id,s.title,s.cover_url,s.starting_price,s.min_bid_increment,s.highest_bid_amount,
            s.bid_count,s.starts_at,s.effective_ends_at,s.status,
            """ + OPEN + " AS biddable ";
    private static final String PAGE = " ORDER BY s.starts_at DESC,s.id DESC LIMIT :size OFFSET :offset";
    private final JdbcClient jdbc;

    AuctionBrowseReader(JdbcClient jdbc) { this.jdbc = jdbc; }

    /** 返回指定大厅页，已到期但尚在等待结算的场次归入结束页。 */
    public PageResult<AuctionCard> lobby(LobbyTab tab, PageQuery page, Instant now) {
        String filter = switch (tab) {
            case ACTIVE -> OPEN;
            case ENDED -> "(s.status IN ('SETTLED','CANCELLED') OR s.status='ACTIVE' AND s.effective_ends_at<=:now)";
            case ALL -> "s.status<>'SCHEDULED'";
        };
        String from = " FROM auction_session s WHERE " + filter;
        Map<String, Object> params = parameters(page, now);
        long count = jdbc.sql("SELECT count(*)" + from).params(params).query(Long.class).single();
        List<AuctionCard> cards = jdbc.sql("SELECT " + CARD + from + PAGE).params(params)
                .query((rs, row) -> card(rs)).list();
        return new PageResult<>(cards, page, count);
    }

    /** 仅检索该会员的参与记录，中标资格同时按场次和所有者匹配。 */
    public PageResult<MyAuction> mine(UUID userId, MyAuctionTab tab, PageQuery page, Instant now) {
        String filter = switch (tab) {
            case BIDDING -> OPEN + " AND h.settlement_state='HELD'";
            case WON -> "h.settlement_state='SETTLED_WINNER'";
            case LOST -> "h.settlement_state='REFUNDED'";
            case ALL -> "true";
        };
        String from = """
                FROM auction_participant_hold h JOIN auction_session s ON s.id=h.auction_id
                LEFT JOIN auction_qualification q ON q.auction_id=h.auction_id AND q.user_id=h.user_id
                WHERE h.user_id=:user AND
                """ + filter;
        Map<String, Object> params = parameters(page, now);
        params.put("user", userId);
        long count = jdbc.sql("SELECT count(*) " + from).params(params).query(Long.class).single();
        List<MyAuction> items = jdbc.sql("SELECT " + CARD + """
                ,h.highest_bid_amount AS my_bid,h.frozen_points,h.settlement_state,
                q.qualification_code,q.qualification_name,q.granted_at
                """ + from + PAGE).params(params).query((rs, row) ->
                new MyAuction(card(rs), rs.getLong("my_bid"), rs.getLong("frozen_points"),
                        rs.getString("settlement_state"), rs.getString("qualification_code") == null
                                ? null : qualification(rs))).list();
        return new PageResult<>(items, page, count);
    }

    /** 取得包含同一时间截点的详情页摘要，调用者已核对场次存在。 */
    public AuctionCard card(UUID id, Instant now) {
        return jdbc.sql("SELECT " + CARD + " FROM auction_session s WHERE s.id=:id")
                .param("id", id).param("now", Timestamp.from(now)).query((rs, row) -> card(rs)).single();
    }

    static Qualification qualification(ResultSet rs) throws SQLException {
        return new Qualification(rs.getString("qualification_code"), rs.getString("qualification_name"),
                rs.getTimestamp("granted_at").toInstant());
    }

    private static AuctionCard card(ResultSet rs) throws SQLException {
        String cover = rs.getString("cover_url");
        return new AuctionCard(rs.getObject("id", UUID.class), rs.getString("title"),
                cover == null ? null : new ExternalUrl(cover).value(), rs.getLong("starting_price"),
                rs.getLong("min_bid_increment"), rs.getObject("highest_bid_amount", Long.class), rs.getInt("bid_count"),
                rs.getTimestamp("starts_at").toInstant(), rs.getTimestamp("effective_ends_at").toInstant(),
                AuctionStatus.valueOf(rs.getString("status")), rs.getBoolean("biddable"));
    }

    private static Map<String, Object> parameters(PageQuery page, Instant now) {
        return new HashMap<>(Map.of("now", Timestamp.from(now), "size", page.size(), "offset", page.offset()));
    }
}
