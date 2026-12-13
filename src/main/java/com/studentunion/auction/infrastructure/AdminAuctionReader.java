package com.studentunion.auction.infrastructure;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import com.studentunion.auction.api.AuctionBrief;
import com.studentunion.auction.application.admin.view.AdminAuctionBid;
import com.studentunion.auction.application.admin.view.AdminAuctionDetail;
import com.studentunion.auction.application.admin.view.AdminAuctionHold;
import com.studentunion.auction.application.admin.view.AdminAuctionStats;
import com.studentunion.auction.application.admin.view.AdminAuctionSummary;
import com.studentunion.auction.application.admin.view.AuctionQualificationEntry;
import com.studentunion.auction.domain.AuctionRules;
import com.studentunion.auction.domain.AuctionStatus;
import com.studentunion.identity.AdminMemberDirectory;
import com.studentunion.identity.PublicAuthorSummary;
import com.studentunion.identity.UserProfileLookup;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.error.BusinessException;
import com.studentunion.shared.error.ResourceNotFoundException;
import com.studentunion.shared.jdbc.JdbcListQuery;

/** 后台资金核查使用同一只读快照读取场次、明细、计数及公开身份资料。 */
@Repository
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AdminAuctionReader {
    private final JdbcClient jdbc;
    private final UserProfileLookup profiles;
    private final Clock clock;

    AdminAuctionReader(JdbcClient jdbc, UserProfileLookup profiles, Clock clock) {
        this.jdbc = jdbc;
        this.profiles = profiles;
        this.clock = clock;
    }

    /** 实际截止时刻即进入待交割，持仓独立聚合以避免重复计算场次。 */
    public AdminAuctionStats stats() {
        return jdbc.sql("""
                SELECT count(*) FILTER (WHERE status = 'SCHEDULED') AS scheduled_count,
                       count(*) FILTER (WHERE status = 'ACTIVE' AND :now < effective_ends_at) AS active_open_count,
                       count(*) FILTER (WHERE status = 'ACTIVE' AND :now >= effective_ends_at) AS due_pending_settlement_count,
                       count(*) FILTER (WHERE status = 'SETTLED') AS settled_count,
                       count(*) FILTER (WHERE status = 'CANCELLED') AS cancelled_count,
                       (SELECT coalesce(sum(frozen_points), 0) FROM auction_participant_hold
                        WHERE settlement_state = 'HELD') AS total_held_points
                FROM auction_session
                """).param("now", Timestamp.from(clock.instant())).query(AdminAuctionStats.class).single();
    }

    /** 以创建时间的半开区间筛选全站场次，同一时刻按 UUID 降序分页。 */
    public PageResult<AdminAuctionSummary> list(@Nullable AuctionStatus status, @Nullable Instant from,
            @Nullable Instant to, PageQuery page) {
        if (from != null && to != null && !from.isBefore(to)) {
            throw new BusinessException("查询截止时间须晚于起点");
        }
        StringBuilder where = new StringBuilder("FROM auction_session WHERE true");
        Map<String, Object> args = new HashMap<>();
        if (status != null) {
            where.append(" AND status = :status");
            args.put("status", status.name());
        }
        if (from != null) {
            where.append(" AND created_at >= :start");
            args.put("start", Timestamp.from(from));
        }
        if (to != null) {
            where.append(" AND created_at < :end");
            args.put("end", Timestamp.from(to));
        }
        JdbcListQuery query = new JdbcListQuery(where.toString(), "created_at DESC, id DESC",
                sql -> jdbc.sql(sql).params(args));
        return query.readPage("""
                id, title, status, starts_at, scheduled_ends_at, effective_ends_at,
                highest_bid_amount, bid_count, version, created_at
                """, page, (rs, row) -> summary(rs));
    }

    /**
     * 运营列表与私聊写入可能共用已提交读事务。场次、总数和每人唯一的历史持仓数须来自同一快照。
     * @return 按创建时刻与标识倒序的场次，包含已退款和已核销的参与者
     */
    public PageResult<AuctionBrief> briefs(@Nullable AuctionStatus status, PageQuery page) {
        String from = "FROM auction_session a WHERE (CAST(:status AS text) IS NULL OR a.status = :status)";
        JdbcListQuery query = new JdbcListQuery(from, "a.created_at DESC, a.id DESC",
                sql -> jdbc.sql(sql).param("status", status == null ? null : status.name()));
        return query.readSnapshotPage("""
                a.id, a.title, a.status, a.version, a.highest_bid_amount, a.bid_count, a.starts_at, a.effective_ends_at,
                (SELECT count(*) FROM auction_participant_hold h WHERE h.auction_id = a.id) AS bidders
                """, page, (rs, row) -> new AuctionBrief(
                rs.getObject("id", UUID.class), rs.getString("title"), rs.getString("status"),
                rs.getLong("version"), rs.getObject("highest_bid_amount", Long.class), rs.getInt("bid_count"),
                rs.getLong("bidders"), rs.getTimestamp("starts_at").toInstant(),
                rs.getTimestamp("effective_ends_at").toInstant()));
    }

    /** 返回配置、实际终态和各类持仓汇总，已取消的场次没有中标资格。 */
    public AdminAuctionDetail detail(UUID auctionId) {
        return jdbc.sql("""
                SELECT s.*, h.held_count, h.held_points_total, h.refunded_count,
                       q.id AS qualification_id, q.auction_id, q.user_id, q.qualification_code, q.qualification_name, q.granted_at,
                       m.username, m.display_name
                FROM auction_session s
                CROSS JOIN LATERAL (
                    SELECT count(*) FILTER (WHERE settlement_state = 'HELD') AS held_count,
                           coalesce(sum(frozen_points), 0) AS held_points_total,
                           count(*) FILTER (WHERE settlement_state = 'REFUNDED') AS refunded_count
                    FROM auction_participant_hold WHERE auction_id = s.id
                ) h LEFT JOIN auction_qualification q ON q.auction_id = s.id
                LEFT JOIN %s m ON m.user_id = q.user_id
                WHERE s.id = ?
                """.formatted(AdminMemberDirectory.VIEW)).param(auctionId).query((rs, i) -> detailRow(rs)).optional()
                .orElseThrow(() -> new ResourceNotFoundException("找不到拍卖场次"));
    }

    /** 全量出价按金额倒序分页，同一场内金额唯一。公开资料在当前页内批量回填。 */
    public PageResult<AdminAuctionBid> bids(UUID auctionId, PageQuery page) {
        requireSession(auctionId);
        JdbcListQuery query = new JdbcListQuery("FROM auction_bid WHERE auction_id = :id", "bid_amount DESC",
                sql -> jdbc.sql(sql).param("id", auctionId));
        PageResult<RawBid> rows = query.readPage("""
                id, bidder_user_id, bid_amount, incremental_freeze_amount, triggered_extension_seconds, placed_at
                """, page,
                (rs, i) -> new RawBid(rs.getObject("id", UUID.class), rs.getObject("bidder_user_id", UUID.class),
                        rs.getLong("bid_amount"), rs.getLong("incremental_freeze_amount"),
                        rs.getInt("triggered_extension_seconds"), rs.getTimestamp("placed_at").toInstant()));
        Map<UUID, PublicAuthorSummary> people = profiles
                .findPublicAuthors(rows.items().stream().map(RawBid::userId).distinct().toList());
        List<AdminAuctionBid> items = rows.items().stream().map(bid -> bid.withProfile(people.get(bid.userId())))
                .toList();
        return new PageResult<>(items, page, rows.totalElements());
    }

    /** 按会员稳定顺序返回当前持仓与关闭时刻，场次不存在返回 404。 */
    public PageResult<AdminAuctionHold> holds(UUID auctionId, PageQuery page) {
        requireSession(auctionId);
        JdbcListQuery query = new JdbcListQuery("FROM auction_participant_hold WHERE auction_id = :id", "user_id",
                sql -> jdbc.sql(sql).param("id", auctionId));
        return query.readPage("user_id, highest_bid_amount, frozen_points, settlement_state, settled_at", page,
                (rs, i) -> new AdminAuctionHold(rs.getObject("user_id", UUID.class), rs.getLong("highest_bid_amount"),
                        rs.getLong("frozen_points"), rs.getString("settlement_state"), nullableTime(rs, "settled_at")));
    }

    /** 发放台账按时间倒序；先按会员名称或场次标题检索，再应用偏移和页长。 */
    public PageResult<AuctionQualificationEntry> qualifications(@Nullable UUID userId, @Nullable UUID auctionId,
            @Nullable String qualificationCode, @Nullable String q, PageQuery page) {
        JdbcListQuery query = qualificationQuery(userId, auctionId, qualificationCode, q);
        long total = query.count();
        List<AuctionQualificationEntry> rows = query.page("""
                aq.id AS qualification_id, aq.auction_id, aq.user_id, aq.qualification_code, aq.qualification_name,
                aq.granted_at, s.title, m.username, m.display_name
                """, page).query((rs, i) -> qualification(rs)).list();
        return new PageResult<>(rows, page, total);
    }

    /** 发放凭据只含资格、场次、会员站内资料与授予时间。 */
    public JdbcClient.StatementSpec exportQualifications(@Nullable UUID userId, @Nullable UUID auctionId,
            @Nullable String qualificationCode, @Nullable String q, int limit) {
        return qualificationQuery(userId, auctionId, qualificationCode, q).first("""
                aq.id, aq.auction_id, s.title AS auction_title, aq.user_id, m.username, m.display_name,
                aq.qualification_code, aq.qualification_name, aq.granted_at AS granted_at_utc
                """, limit);
    }

    private JdbcListQuery qualificationQuery(@Nullable UUID userId, @Nullable UUID auctionId,
            @Nullable String qualificationCode, @Nullable String q) {
        StringBuilder where = new StringBuilder("""
                 FROM auction_qualification aq JOIN auction_session s ON s.id = aq.auction_id
                 JOIN %s m ON m.user_id = aq.user_id WHERE true
                """.formatted(AdminMemberDirectory.VIEW));
        Map<String, Object> args = new HashMap<>();
        if (userId != null) {
            where.append(" AND aq.user_id = :user");
            args.put("user", userId);
        }
        if (auctionId != null) {
            where.append(" AND aq.auction_id = :auction");
            args.put("auction", auctionId);
        }
        if (qualificationCode != null) {
            where.append(" AND qualification_code = :code");
            args.put("code", qualificationCode);
        }
        if (q != null && !q.isBlank()) {
            where.append("""
                     AND (strpos(lower(m.username), lower(:q)) > 0 OR strpos(lower(m.display_name), lower(:q)) > 0
                          OR strpos(lower(s.title), lower(:q)) > 0)
                    """);
            args.put("q", q.strip());
        }
        return new JdbcListQuery(where.toString(), "aq.granted_at DESC, aq.id DESC", sql -> jdbc.sql(sql).params(args));
    }

    private void requireSession(UUID id) {
        if (!jdbc.sql("SELECT EXISTS(SELECT 1 FROM auction_session WHERE id = ?)").param(id).query(Boolean.class)
                .single()) {
            throw new ResourceNotFoundException("找不到拍卖场次");
        }
    }

    private static AdminAuctionSummary summary(ResultSet rs) throws SQLException {
        return new AdminAuctionSummary(rs.getObject("id", UUID.class), rs.getString("title"),
                AuctionStatus.valueOf(rs.getString("status")), rs.getTimestamp("starts_at").toInstant(),
                rs.getTimestamp("scheduled_ends_at").toInstant(), rs.getTimestamp("effective_ends_at").toInstant(),
                rs.getObject("highest_bid_amount", Long.class), rs.getInt("bid_count"), rs.getLong("version"),
                rs.getTimestamp("created_at").toInstant());
    }

    private static AdminAuctionDetail detailRow(ResultSet rs) throws SQLException {
        AdminAuctionSummary summary = summary(rs);
        AuctionRules rules = new AuctionRules(rs.getLong("starting_price"), rs.getLong("min_bid_increment"),
                rs.getInt("anti_sniping_window_seconds"), rs.getInt("extension_step_seconds"),
                rs.getInt("max_total_extension_seconds"), rs.getString("reward_qualification_code"),
                rs.getString("reward_qualification_name"));
        AuctionQualificationEntry granted = rs.getObject("qualification_id") == null ? null : qualification(rs);
        return new AdminAuctionDetail(
                summary.auctionId(),
                summary.title(),
                rs.getString("item_description"),
                rs.getString("rules_text"),
                rs.getString("notice_text"),
                rs.getString("cover_url"),
                rules,

                summary.status(),
                summary.startsAt(),
                summary.scheduledEndsAt(),
                summary.effectiveEndsAt(),
                rs.getInt("total_extended_seconds"),

                summary.highestBidAmount(),
                rs.getObject("highest_bidder_user_id", UUID.class),
                summary.bidCount(),
                nullableTime(rs, "settled_at"),

                summary.version(),
                summary.createdAt(),
                rs.getTimestamp("modified_at").toInstant(),

                rs.getLong("held_count"),
                rs.getBigDecimal("held_points_total").toBigIntegerExact(),
                rs.getLong("refunded_count"),

                rs.getObject("user_id", UUID.class),
                granted);
    }

    private static AuctionQualificationEntry qualification(ResultSet rs) throws SQLException {
        return new AuctionQualificationEntry(rs.getObject("qualification_id", UUID.class),
                rs.getObject("auction_id", UUID.class),
                rs.getObject("user_id", UUID.class), rs.getString("qualification_code"),
                rs.getString("qualification_name"),
                rs.getString("title"), rs.getString("username"), rs.getString("display_name"),
                rs.getTimestamp("granted_at").toInstant());
    }

    private static @Nullable Instant nullableTime(ResultSet rs, String column) throws SQLException {
        Timestamp value = rs.getTimestamp(column);
        return value == null ? null : value.toInstant();
    }

    /**
     * 本页出价在补充出价人的公开资料前所需的数据库列。
     *
     * @param id 该笔出价记录的唯一标识
     * @param userId 提交这笔出价的站内会员标识，用于关联其公开资料
     * @param amount 该笔已接受出价的整数积分总额
     * @param increment 本次相对本人原持仓追加冻结的整数积分
     * @param extension 本笔出价实际增加的截止时间秒数，未延时为零
     * @param placedAt 服务端受理这次有效出价的 UTC 时刻
     */
    private record RawBid(
            UUID id,
            UUID userId,
            long amount,
            long increment,
            int extension,
            Instant placedAt) {
        AdminAuctionBid withProfile(@Nullable PublicAuthorSummary profile) {
            return new AdminAuctionBid(id, userId, profile == null ? null : profile.displayName(),
                    profile == null || profile.avatarUrl() == null ? null : profile.avatarUrl().value(),
                    amount, increment, extension, placedAt);
        }
    }
}
