package com.studentunion.incentive.infrastructure.ranking;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.studentunion.identity.AdminMemberDirectory;
import com.studentunion.incentive.application.ranking.view.AdminRankingDay;
import com.studentunion.incentive.application.ranking.view.AdminRankingEntry;
import com.studentunion.shared.domain.PageQuery;
import com.studentunion.shared.domain.PageResult;
import com.studentunion.shared.jdbc.JdbcListQuery;

/** 全站运营日榜使用身份模块的只读契约补充账号名，公开榜单继续使用脱敏投影。 */
@Repository
public class AdminRankingReader {
    private static final String LIVE = """
            SELECT s.stat_date, s.user_id, s.message_count, 0 AS reward_points,
                   row_number() OVER (ORDER BY s.message_count DESC, s.user_id) AS rank_position,
                   m.username, m.display_name
              FROM speech_daily_stat s JOIN %s m USING (user_id)
             WHERE s.stat_date = :day AND s.message_count > 0 AND m.active_telegram_member
            """.formatted(AdminMemberDirectory.VIEW);
    private static final String SETTLED = """
            SELECT s.stat_date, s.user_id, s.message_count, s.reward_points, s.rank_position, m.username, m.display_name
              FROM speech_daily_ranking s LEFT JOIN %s m USING (user_id)
             WHERE s.stat_date = :day AND s.settlement_status = 'SETTLED'
            """.formatted(AdminMemberDirectory.VIEW);
    private static final String MATCH = """
            (CAST(:q AS text) IS NULL OR strpos(lower(username), lower(:q)) > 0
                                      OR strpos(lower(display_name), lower(:q)) > 0)
            """;
    private final JdbcClient jdbc;
    private final SpeechRankingStore store;

    AdminRankingReader(JdbcClient jdbc, SpeechRankingStore store) {
        this.jdbc = jdbc;
        this.store = store;
    }

    /**
     * 当前读事务提供一致快照。先计算全榜名次，再筛选匹配的账号及分页；
     * 即使匹配页为空，也返回全榜人数和正确的筛选总数。
     */
    public AdminRankingDay day(LocalDate date, @Nullable String q, PageQuery page) {
        Instant settledAt = store.settledAt(date).orElse(null);
        String from = ranked(settledAt != null);
        Counts counts = bind("SELECT count(*), count(*) FILTER (WHERE " + MATCH + ")" + from, date, q)
                .query((rs, row) -> new Counts(rs.getInt(1), rs.getLong(2))).single();
        List<AdminRankingEntry> entries = filtered(from, date, q)
                .page("stat_date, user_id, rank_position, message_count, reward_points, username", page)
                .query(AdminRankingEntry.class).list();
        return new AdminRankingDay(date, settledAt != null, settledAt, counts.participants(),
                new PageResult<>(entries, page, counts.matches()));
    }

    /** 在调用方的读快照内选择实时榜或终榜，关键词匹配后仍导出全榜名次。 */
    public JdbcClient.StatementSpec export(LocalDate date, @Nullable String q, int limit) {
        return filtered(ranked(store.isClosed(date)), date, q).first("""
                stat_date AS stat_date_utc, user_id, username, rank_position, message_count, reward_points
                """, limit);
    }

    private static String ranked(boolean settled) {
        return " FROM (" + (settled ? SETTLED : LIVE) + ") ranked ";
    }

    private JdbcListQuery filtered(String from, LocalDate date, @Nullable String q) {
        return new JdbcListQuery(from + " WHERE " + MATCH, "rank_position", sql -> bind(sql, date, q));
    }

    private JdbcClient.StatementSpec bind(String sql, LocalDate date, @Nullable String q) {
        return jdbc.sql(sql).param("day", date).param("q", q == null || q.isBlank() ? null : q.strip());
    }

    /**
     * @param participants 当日全榜人数
     * @param matches 应用关键词筛选后的参榜人数
     */
    private record Counts(int participants, long matches) {}
}
