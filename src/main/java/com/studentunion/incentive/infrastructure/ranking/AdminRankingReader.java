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

/** 全站运营日榜使用身份模块的只读契约补充账号名，公开榜单继续使用脱敏投影。 */
@Repository
public class AdminRankingReader {
    private static final String LIVE = """
            SELECT s.stat_date, s.user_id, s.message_count, 0 AS reward_points,
                   row_number() OVER (ORDER BY s.message_count DESC, s.user_id) AS rank_position,
                   m.username, m.display_name
              FROM speech_daily_stat s JOIN %s m USING (user_id)
             WHERE s.stat_date=:day AND s.message_count>0 AND m.active_telegram_member
            """.formatted(AdminMemberDirectory.VIEW);
    private static final String SETTLED = """
            SELECT s.stat_date, s.user_id, s.message_count, s.reward_points, s.rank_position, m.username, m.display_name
              FROM speech_daily_ranking s LEFT JOIN %s m USING (user_id)
             WHERE s.stat_date=:day AND s.settlement_status='SETTLED'
            """.formatted(AdminMemberDirectory.VIEW);
    private static final String MATCH = """
            (CAST(:q AS text) IS NULL OR strpos(lower(username), lower(:q)) > 0
                                      OR strpos(lower(display_name), lower(:q)) > 0)
            """;
    private final JdbcClient jdbc;

    AdminRankingReader(JdbcClient jdbc) { this.jdbc = jdbc; }

    /**
     * 当前读事务提供一致快照。先计算全榜名次，再筛选匹配的账号及分页；
     * 即使匹配页为空，也返回全榜人数和正确的筛选总数。
     */
    public AdminRankingDay day(LocalDate date, @Nullable Instant settledAt, @Nullable String q, PageQuery page) {
        String from = " FROM (" + (settledAt == null ? LIVE : SETTLED) + ") ranked ";
        @Nullable String keyword = q == null || q.isBlank() ? null : q.strip();
        Counts counts = jdbc.sql("SELECT count(*), count(*) FILTER (WHERE " + MATCH + ")" + from)
                .param("day", date).param("q", keyword)
                .query((rs, row) -> new Counts(rs.getInt(1), rs.getLong(2))).single();
        List<AdminRankingEntry> entries = jdbc.sql("SELECT stat_date,user_id,rank_position,message_count,reward_points,username"
                        + from + " WHERE " + MATCH + " ORDER BY rank_position LIMIT :size OFFSET :offset")
                .param("day", date).param("q", keyword).param("size", page.size()).param("offset", page.offset())
                .query(AdminRankingEntry.class).list();
        return new AdminRankingDay(date, settledAt != null, settledAt, counts.participants(),
                new PageResult<>(entries, page, counts.matches()));
    }

    private record Counts(int participants, long matches) {}
}
